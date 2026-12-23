package com.ebad.alrahman.notif;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

/** The one system permission the alerts still need on modern Android: notifications. */
public final class NotifPermissions {

    public static final int REQ_NOTIFICATIONS = 4711;

    private NotifPermissions() {}

    /** Ask for POST_NOTIFICATIONS (Android 13+). Harmless no-op on older versions. */
    public static void requestNotifications(Activity a) {
        if (Build.VERSION.SDK_INT >= 33) {
            a.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIFICATIONS);
        }
    }

    public static Intent appNotificationSettings(Context c) {
        Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
        i.putExtra(Settings.EXTRA_APP_PACKAGE, c.getPackageName());
        return i;
    }

    public static boolean ignoringBatteryOptimisation(Context c) {
        if (Build.VERSION.SDK_INT < 23) return true;
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName());
    }
}
