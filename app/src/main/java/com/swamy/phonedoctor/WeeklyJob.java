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
    static final String CHANNEL = "pd_weekly";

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
                    check();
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
