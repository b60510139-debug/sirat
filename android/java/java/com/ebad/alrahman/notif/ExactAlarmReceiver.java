package com.ebad.alrahman.notif;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * أندرويد بيبعت البث ده لحظة ما المستخدم يفتح إذن المنبهات الدقيقة.
 * لما الإذن يتقفل، النظام بيمسح كل المنبهات المسلّحة، فبنسلّح تاني فورًا.
 */
public class ExactAlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            if (ExactAlarms.can(context)) NotifScheduler.scheduleAll(context);
        } catch (Throwable t) {
            AlarmLog.fail(context, "exactGrant:" + t.getClass().getSimpleName());
        }
    }
}
