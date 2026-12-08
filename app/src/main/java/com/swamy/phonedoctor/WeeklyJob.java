package com.swamy.phonedoctor;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

/** వారానికి ఒకసారి స్టోరేజ్ చూసి "క్లీన్ చేయమంటారా?" అని గుర్తు చేస్తుంది. ఏదీ దానంతట అదే తీసేయదు. */
public class WeeklyJob extends JobService {
    static final int JOB_ID = 4401;
    static final int JOB_LOW = 4402;
    static final String CHANNEL = "pd_weekly";
    static final String CHANNEL_LOW = "pd_low";

    /** స్టోరేజ్ 15% కంటే తక్కువ ఖాళీ అయితే (రోజుకు ఒకసారి) హెచ్చరిక. ప్రతి 6 గంటలకు చూస్తుంది. */
    static void scheduleLow(Context c, boolean on) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        if (!on) {
            js.cancel(JOB_LOW);
            return;
        }
        for (JobInfo j : js.getAllPendingJobs()) {
            if (j.getId() == JOB_LOW) return;
        }
        JobInfo ji = new JobInfo.Builder(JOB_LOW, new ComponentName(c, WeeklyJob.class))
                .setPeriodic(6L * 3600 * 1000)
                .setPersisted(true)
                .build();
        js.schedule(ji);
    }

    private void checkLow() {
        long[] st = Util.storage();
        int freePct = (int) (st[1] * 100 / Math.max(1, st[0]));
        if (freePct >= 15) return;
        long last = Util.prefs(this).getLong("low_last", 0);
        long now = System.currentTimeMillis();
        if (now - last < 20L * 3600 * 1000) return;
        Util.prefs(this).edit().putLong("low_last", now).apply();
        String text = "ఫోన్ మెమరీ ఖాళీ " + freePct + "% మాత్రమే ఉంది (కనీసం 15% ఉండాలి). "
                + "ఫోన్ నెమ్మదిస్తుంది, కాల్ స్క్రీన్ ఆలస్యం అవుతుంది. ఇప్పుడే క్లీన్ చేయండి.";
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        nm.createNotificationChannel(new NotificationChannel(CHANNEL_LOW, "మెమరీ తక్కువ హెచ్చరిక",
                NotificationManager.IMPORTANCE_HIGH));
        PendingIntent pi = PendingIntent.getActivity(this, 1,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL_LOW)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("ఫోన్ డాక్టర్: మెమరీ తక్కువ!")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        nm.notify(7002, n);
    }

    static void schedule(Context c, boolean on) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        if (!on) {
            js.cancel(JOB_ID);
            return;
        }
        JobInfo ji = new JobInfo.Builder(JOB_ID, new ComponentName(c, WeeklyJob.class))
                .setPeriodic(7L * 24 * 3600 * 1000)
                .setPersisted(true)
                .build();
        js.schedule(ji);
    }

    @Override
    public boolean onStartJob(final JobParameters params) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (params.getJobId() == JOB_LOW) checkLow();
                    else check();
                } catch (Throwable ignored) {
                }
                jobFinished(params, false);
            }
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }

    private void check() {
        long[] st = Util.storage();
        int freePct = (int) (st[1] * 100 / Math.max(1, st[0]));
        long junk = 0;
        if (Util.hasAllFiles(this)) {
            junk = Scanner.quickTotal(this);
        }
        if (freePct >= 25 && junk < 500L * 1024 * 1024) return;
        String text = "స్టోరేజ్ " + (100 - freePct) + "% నిండింది";
        if (junk > 0) text += ", సుమారు " + Util.size(junk) + " చెత్త ఉంది";
        text += ". క్లీన్ చేయమంటారా?";

        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "వారం రిమైండర్",
                NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent pi = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("ఫోన్ డాక్టర్")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        nm.notify(7001, n);
    }
}
