package com.ebad.alrahman.notif;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Fires one alert, then re-arms everything for the following day. */
public class AlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String kind = intent.getStringExtra("kind");
        if (kind == null) kind = "";
        AlarmLog.fire(context, kind);
        AlarmLog.setStage(context, "fired:" + kind);
        try {
            if ("guard".equals(kind)) {
                /* الحارس: مش بينبّه حد، بس بيعيد التسليح */
            } else if (kind.startsWith("prayer:")) {
                NotifHelper.showPrayer(context, Integer.parseInt(kind.substring(7)));
            } else if ("salawat".equals(kind)) {
                Salawat.show(context);
            } else if ("adhkar:morning".equals(kind)) {
                NotifHelper.showAdhkar(context, true);
            } else if ("adhkar:evening".equals(kind)) {
                NotifHelper.showAdhkar(context, false);
            }
        } finally {
            try { NotifScheduler.scheduleAll(context); }
            catch (Throwable t) { AlarmLog.fail(context, "rearm:" + t.getClass().getSimpleName()); }
        }
    }
}
