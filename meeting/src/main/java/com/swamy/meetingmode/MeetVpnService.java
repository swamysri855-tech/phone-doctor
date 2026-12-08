package com.swamy.meetingmode;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.VpnService;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;

import java.util.HashSet;
import java.util.Set;

/**
 * మీటింగ్ మోడ్: ఎంచుకున్న యాప్‌ల (వాట్సాప్ మొదలైనవి) ఇంటర్నెట్‌ను Wi-Fi అయినా, మొబైల్ డేటా అయినా పూర్తిగా ఆపుతుంది.
 * ఆ యాప్‌ల ట్రాఫిక్ మాత్రమే ఈ VPN లోకి వెళ్తుంది, మేము దాన్ని ఎక్కడికీ పంపం. ఏ డేటానూ చదవం.
 */
public class MeetVpnService extends VpnService {
    static final String A_START = "com.swamy.meetingmode.START";
    static final String A_STOP = "com.swamy.meetingmode.STOP";
    static final int N_ON = 1, N_REMIND = 2;
    static final String CH_ON = "mm_on", CH_REMIND = "mm_remind";

    private ParcelFileDescriptor tun;
    private final Handler h = new Handler(Looper.getMainLooper());
    private long startedAt = 0;
    private Runnable remind, autoEnd;

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("mm", MODE_PRIVATE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? A_START : intent.getAction();
        if (A_STOP.equals(a)) {
            stopMeeting("మీటింగ్ మోడ్ ఆపాను");
            return START_NOT_STICKY;
        }
        if (intent == null && !prefs(this).getBoolean("on", false)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (tun == null) startMeeting();
        return START_STICKY;
    }

    private void startMeeting() {
        SharedPreferences sp = prefs(this);
        Set<String> apps = sp.getStringSet("apps", new HashSet<String>());
        try {
            Builder b = new Builder();
            b.setSession("మీటింగ్ మోడ్");
            b.addAddress("10.98.0.2", 32);
            b.addRoute("0.0.0.0", 0);
            try {
                b.addAddress("fd98::2", 128);
                b.addRoute("::", 0);
            } catch (Exception ignored) {
            }
            int n = 0;
            for (String p : apps) {
                try {
                    b.addAllowedApplication(p);
                    n++;
                } catch (PackageManager.NameNotFoundException ignored) {
                }
            }
            if (n == 0) { // ఒక్క యాప్ లేకపోతే అన్ని యాప్‌లు ఆగిపోతాయి, అందుకే స్థాపించం
                sp.edit().putBoolean("on", false).apply();
                stopSelf();
                return;
            }
            tun = b.establish();
        } catch (Exception e) {
            tun = null;
        }
        if (tun == null) {
            sp.edit().putBoolean("on", false).apply();
            stopSelf();
            return;
        }
        startedAt = System.currentTimeMillis();
        sp.edit().putBoolean("on", true).putLong("since", startedAt).apply();
        channels();
        postOngoing();
        scheduleTimers();
    }

    private void scheduleTimers() {
        cancelTimers();
        remind = new Runnable() {
            @Override
            public void run() {
                postReminder();
                h.postDelayed(this, 30 * 60 * 1000L);
            }
        };
        h.postDelayed(remind, 30 * 60 * 1000L);
        int min = prefs(this).getInt("auto_min", 0);
        if (min > 0) {
            autoEnd = new Runnable() {
                @Override
                public void run() {
                    stopMeeting("సమయం ముగిసింది, మీటింగ్ మోడ్ ఆపాను");
                }
            };
            h.postDelayed(autoEnd, min * 60 * 1000L);
        }
    }

    private void cancelTimers() {
        if (remind != null) h.removeCallbacks(remind);
        if (autoEnd != null) h.removeCallbacks(autoEnd);
        remind = null;
        autoEnd = null;
    }

    private void channels() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(CH_ON, "మీటింగ్ మోడ్ ఆన్‌లో ఉంది",
                NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel(CH_REMIND, "మీటింగ్ మోడ్ గుర్తు చేయడం",
                NotificationManager.IMPORTANCE_HIGH));
    }

    private String statusText() {
        long mins = (System.currentTimeMillis() - startedAt) / 60000;
        String s = "వాట్సాప్ ఇంటర్నెట్ ఆపి ఉంది • " + mins + " నిమిషాలుగా";
        if (prefs(this).getBoolean("calls_on", false)) s += "\nకాల్స్ కూడా ఆపి ఉన్నాయి. మీటింగ్ తర్వాత వాటిని రద్దు చేయండి.";
        return s;
    }

    private Notification.Builder base(String ch) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent po = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, MeetVpnService.class).setAction(A_STOP);
        PendingIntent ps = PendingIntent.getService(this, 1, stop, PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder nb = new Notification.Builder(this, ch)
                .setSmallIcon(android.R.drawable.ic_lock_silent_mode)
                .setContentTitle("🔕 మీటింగ్ మోడ్ ఆన్‌లో ఉంది")
                .setContentText(statusText())
                .setStyle(new Notification.BigTextStyle().bigText(statusText()))
                .setContentIntent(po)
                .addAction(new Notification.Action.Builder(null, "ఆపు", ps).build());
        return nb;
    }

    private void postOngoing() {
        Notification n = base(CH_ON).setOngoing(true).build();
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(N_ON, n);
    }

    private void postReminder() {
        Notification n = base(CH_REMIND).setAutoCancel(true)
                .setContentTitle("⏰ మీటింగ్ మోడ్ ఇంకా ఆన్‌లో ఉంది").build();
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.notify(N_REMIND, n);
        postOngoing();
    }

    private void stopMeeting(String msg) {
        cancelTimers();
        closeTun();
        prefs(this).edit().putBoolean("on", false).apply();
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.cancel(N_ON);
        nm.cancel(N_REMIND);
        channels();
        String extra = prefs(this).getBoolean("calls_on", false)
                ? "\n⚠ కాల్స్ ఇంకా ఆపి ఉన్నాయి. యాప్ తెరిచి 'కాల్స్ రద్దు' నొక్కండి." : "";
        Notification n = new Notification.Builder(this, CH_REMIND)
                .setSmallIcon(android.R.drawable.ic_lock_silent_mode)
                .setContentTitle(msg)
                .setContentText("వాట్సాప్ మళ్లీ సాధారణంగా పని చేస్తుంది." + extra)
                .setStyle(new Notification.BigTextStyle().bigText("వాట్సాప్ మళ్లీ సాధారణంగా పని చేస్తుంది." + extra))
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(this, 2, new Intent(this, MainActivity.class),
                        PendingIntent.FLAG_IMMUTABLE))
                .build();
        nm.notify(N_REMIND, n);
        stopSelf();
    }

    private void closeTun() {
        if (tun != null) {
            try {
                tun.close();
            } catch (Exception ignored) {
            }
            tun = null;
        }
    }

    @Override
    public void onRevoke() { // వేరే VPN యాప్ ఆన్ చేస్తే
        stopMeeting("వేరే VPN ఆన్ అయింది, మీటింగ్ మోడ్ ఆగింది");
        super.onRevoke();
    }

    @Override
    public void onDestroy() {
        cancelTimers();
        closeTun();
        super.onDestroy();
    }
}
