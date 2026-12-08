package com.swamy.phonedoctor;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.VpnService;

/** ఫోన్ ఆన్ అయ్యాక రక్షణ, వారం రిమైండర్ మళ్లీ ప్రారంభిస్తుంది. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        try {
            if (Util.prefs(ctx).getBoolean("guard_on", false) && VpnService.prepare(ctx) == null) {
                Intent i = new Intent(ctx, GuardVpnService.class);
                i.setAction(GuardVpnService.A_START);
                ctx.startService(i);
            }
        } catch (Exception ignored) {
        }
        try {
            if (Util.prefs(ctx).getBoolean("weekly", false)) {
                WeeklyJob.schedule(ctx, true);
            }
            if (Util.prefs(ctx).getBoolean("low_alert", true)) {
                WeeklyJob.scheduleLow(ctx, true);
            }
        } catch (Exception ignored) {
        }
    }
}
