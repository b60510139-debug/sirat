package com.ebad.alrahman.notif;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Alarms do not survive a reboot, an app update, or a clock/timezone change.
 * Any of those drops every pending alarm, so rebuild them here.
 */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String a = intent.getAction();
        if (a == null) return;
        if ("android.intent.action.LOCKED_BOOT_COMPLETED".equals(a)
                || Intent.ACTION_BOOT_COMPLETED.equals(a)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)
                || Intent.ACTION_TIME_CHANGED.equals(a)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(a)) {
            try { NotifScheduler.scheduleAll(context); }
            catch (Throwable t) { AlarmLog.fail(context, "boot:" + t.getClass().getSimpleName()); }
        }
    }
}
