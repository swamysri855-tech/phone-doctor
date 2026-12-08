package com.swamy.phonedoctor;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.VpnService;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * మొబైల్ డేటా రక్షణ.
 * Wi-Fi లేనప్పుడు (మొబైల్ డేటా మాత్రమే ఉన్నప్పుడు) ఎంచుకున్న యాప్‌ల ఇంటర్నెట్‌ను ఆపుతుంది.
 * పని చేసే విధానం: ఎంచుకున్న యాప్‌ల ట్రాఫిక్ మాత్రమే ఈ VPN లోకి వెళ్తుంది, మేము దాన్ని ఎక్కడికీ పంపం
 * (అందువల్ల ఆ యాప్‌లకు నెట్ ఉండదు). మిగతా యాప్‌లు సాధారణంగా పని చేస్తాయి.
 * ఏ డేటా చదవం, ఎక్కడికీ పంపం.
 */
public class GuardVpnService extends VpnService {
    static final String A_START = "com.swamy.phonedoctor.GUARD_START";
    static final String A_STOP = "com.swamy.phonedoctor.GUARD_STOP";

    private ParcelFileDescriptor tun = null;
    private String lastSig = "";
    private ConnectivityManager cm;
    private ConnectivityManager.NetworkCallback wifiCb;
    private final HashSet<Network> wifiNets = new HashSet<>();
    private final Handler h = new Handler(Looper.getMainLooper());

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? A_START : intent.getAction();
        if (A_STOP.equals(action)) {
            Util.prefs(this).edit().putBoolean("guard_on", false).apply();
            closeTun();
            unregisterCb();
            stopSelf();
            return START_NOT_STICKY;
        }
        registerCb();
        applyState();
        return START_STICKY;
    }

    private void registerCb() {
        if (wifiCb != null) return;
        try {
            cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            NetworkRequest req = new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .build();
            wifiCb = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(final Network network) {
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            wifiNets.add(network);
                            applyState();
                        }
                    });
                }

                @Override
                public void onLost(final Network network) {
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            wifiNets.remove(network);
                            applyState();
                        }
                    });
                }
            };
            cm.registerNetworkCallback(req, wifiCb);
        } catch (Exception e) {
            wifiCb = null;
        }
    }

    private void unregisterCb() {
        try {
            if (cm != null && wifiCb != null) cm.unregisterNetworkCallback(wifiCb);
        } catch (Exception ignored) {
        }
        wifiCb = null;
        wifiNets.clear();
    }

    private void applyState() {
        SharedPreferences sp = Util.prefs(this);
        boolean on = sp.getBoolean("guard_on", false);
        Set<String> blocked = sp.getStringSet("blocked", new HashSet<String>());
        boolean onWifi = !wifiNets.isEmpty();
        boolean want = on && !onWifi && blocked != null && !blocked.isEmpty();
        if (!want) {
            closeTun();
            return;
        }
        ArrayList<String> list = new ArrayList<>(blocked);
        Collections.sort(list);
        String sig = list.toString();
        if (tun != null && sig.equals(lastSig)) return;
        closeTun();
        try {
            Builder b = new Builder();
            b.setSession("ఫోన్ డాక్టర్ - మొబైల్ డేటా రక్షణ");
            b.addAddress("10.99.0.2", 32);
            b.addRoute("0.0.0.0", 0);
            try {
                b.addAddress("fd99::2", 128);
                b.addRoute("::", 0);
            } catch (Exception ignored) {
            }
            int added = 0;
            for (String pkg : list) {
                try {
                    b.addAllowedApplication(pkg);
                    added++;
                } catch (PackageManager.NameNotFoundException ignored) {
                }
            }
            if (added == 0) return; // ఒక్క యాప్ కూడా లేకపోతే అన్ని యాప్‌లు ఆగిపోతాయి - అందుకే స్థాపించం
            tun = b.establish();
            lastSig = sig;
        } catch (Exception e) {
            tun = null;
        }
    }

    private void closeTun() {
        if (tun != null) {
            try {
                tun.close();
            } catch (Exception ignored) {
            }
            tun = null;
        }
        lastSig = "";
    }

    @Override
    public void onRevoke() {
        Util.prefs(this).edit().putBoolean("guard_on", false).apply();
        closeTun();
        unregisterCb();
        super.onRevoke();
    }

    @Override
    public void onDestroy() {
        closeTun();
        unregisterCb();
        super.onDestroy();
    }
}
