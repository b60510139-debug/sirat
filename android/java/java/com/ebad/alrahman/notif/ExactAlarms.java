package com.ebad.alrahman.notif;

import android.app.Activity;
import android.app.AlarmManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

/**
 * إذن «المنبهات والتذكيرات».
 *
 * من أندرويد ١٢ وطالع، setAlarmClock (وكل setExact*) بيرمي SecurityException لو التطبيق
 * مش حاصل على SCHEDULE_EXACT_ALARM أو USE_EXACT_ALARM. المانيفست بيطلب الاتنين، لكن
 * USE_EXACT_ALARM بيتلغى على بعض الأجهزة وSCHEDULE_EXACT_ALARM محتاج موافقة المستخدم،
 * فبنفحص الحالة قبل كل تسليح بدل ما نفترض.
 */
public final class ExactAlarms {

    private static final String P = "ebad_alarm_log";
    private static final String K_ASKED = "exact_asked";

    private ExactAlarms() {}

    /** يقدر يسلّح منبهات دقيقة؟ (أقل من ١٢ = أيوه دايمًا) */
    public static boolean can(Context c) {
        try {
            if (Build.VERSION.SDK_INT < 31) return true;
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            return am != null && am.canScheduleExactAlarms();
        } catch (Throwable t) {
            return true;
        }
    }

    public static Intent settingsIntent(Context c) {
        if (Build.VERSION.SDK_INT >= 31) {
            Intent i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
            i.setData(Uri.parse("package:" + c.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return i;
        }
        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        i.setData(Uri.parse("package:" + c.getPackageName()));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }

    public static void request(Activity a) {
        try {
            a.startActivity(settingsIntent(a));
        } catch (Throwable t) {
            try {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                i.setData(Uri.parse("package:" + a.getPackageName()));
                a.startActivity(i);
            } catch (Throwable ignored) {}
        }
    }

    /**
     * مرة واحدة بس بعد التثبيت: لو الإذن ناقص بنفتح شاشة السماح لوحدنا.
     * المستخدم مش بيعمل خطوات على تليفونه، فالسكوت هنا معناه أذان مش هيضرب خالص.
     */
    public static void askOnce(Activity a) {
        try {
            SharedPreferences sp = a.getSharedPreferences(P, Context.MODE_PRIVATE);
            if (sp.getBoolean(K_ASKED, false)) return;
            if (can(a)) { sp.edit().putBoolean(K_ASKED, true).apply(); return; }
            sp.edit().putBoolean(K_ASKED, true).apply();
            request(a);
        } catch (Throwable ignored) {}
    }

    /** المستخدم رفض؟ منعرضش تاني غير من الزرار. */
    public static void markAsked(Context c) {
        try { c.getSharedPreferences(P, Context.MODE_PRIVATE).edit().putBoolean(K_ASKED, true).apply(); }
        catch (Throwable ignored) {}
    }
}
