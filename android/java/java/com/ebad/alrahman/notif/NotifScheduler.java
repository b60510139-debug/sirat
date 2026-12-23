package com.ebad.alrahman.notif;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Calendar;

/**
 * Schedules every alert and re-arms them after each fire.
 *
 * The five prayer alerts use AlarmManager.setAlarmClock(): it is the API Android intends for a
 * user-visible alarm like an adhan, it shows the alarm icon in the status bar, and it is exempt
 * from Doze and from the foreground-service launch restrictions.
 *
 * [1.61] setAlarmClock is an exact alarm: from Android 12 an app that targets 31+ must hold
 * SCHEDULE_EXACT_ALARM or USE_EXACT_ALARM or the call throws SecurityException. The manifest
 * declares both, but USE_EXACT_ALARM can be withdrawn and SCHEDULE_EXACT_ALARM needs the user's
 * consent, so every pass checks canScheduleExactAlarms() first and falls back to
 * setAndAllowWhileIdle — a late adhan beats no adhan.
 *
 * Nothing here cancels an existing alarm before its replacement is armed, and one failing prayer
 * never stops the rest.
 */
public final class NotifScheduler {

    /**
     * المكان الافتراضي (الغردقة) لو المستخدم لسه ما اختارش. المكان الفعلي بيتقرأ من
     * NotifPrefs في كل جدولة، وهو اللي طبقة الويب بتحفظه من شاشة المواقيت.
     */
    public static final double LAT = NotifPrefs.DEFAULT_LAT, LNG = NotifPrefs.DEFAULT_LNG;

    public static final String[] PRAYER_LABEL = {"الفجر", "الظهر", "العصر", "المغرب", "العشاء"};
    /** Indices into PrayerTimes for the five prayers we alert on. */
    private static final int[] PRAYER_INDEX = {PrayerTimes.FAJR, PrayerTimes.DHUHR, PrayerTimes.ASR, PrayerTimes.MAGHRIB, PrayerTimes.ISHA};

    private static final int RC_ADHKAR_MORNING = 101;
    private static final int RC_ADHKAR_EVENING = 102;
    private static final int RC_PRAYER = 200;
    private static final int RC_TEST = 299;
    private static final int RC_SALAWAT = 301;
    private static final int RC_GUARD = 103;

    private NotifScheduler() {}

    public static void scheduleAll(Context c) {
        NotifHelper.ensureChannels(c);
        /* الويدجت بيتحدّث في نفس اللحظة اللي بنعيد فيها التسليح. */
        try { com.ebad.alrahman.widget.PrayerWidget.update(c); } catch (Throwable ignored) {}

        long now = System.currentTimeMillis();
        boolean exact = ExactAlarms.can(c);
        int ok = 0;
        int tried = 0;

        /* منبّه حارس كل يوم ١٢:٠٥ بالليل: بيعيد تسليح كل حاجة لو أي منبّه اتمسح أو ضاع */
        tried++;
        if (armExact(c, RC_GUARD, guardAt(now), "guard")) ok++;

        if (NotifPrefs.adhkarOn(c)) {
            tried += 2;
            if (armInexact(c, RC_ADHKAR_MORNING, nextClock(c, NotifPrefs.morningMin(c), now), "adhkar:morning")) ok++;
            if (armInexact(c, RC_ADHKAR_EVENING, nextClock(c, NotifPrefs.eveningMin(c), now), "adhkar:evening")) ok++;
        } else {
            cancel(c, RC_ADHKAR_MORNING);
            cancel(c, RC_ADHKAR_EVENING);
        }

        /* [1.61] تذكير الصلاة على النبي: منبّه دقيق متسلسل، صامت، وكل ضربة بتسلّح اللي بعدها */
        if (NotifPrefs.salawatOn(c)) {
            tried++;
            if (armPrecise(c, RC_SALAWAT, now + NotifPrefs.salawatMin(c) * 60000L, "salawat")) ok++;
        } else {
            cancel(c, RC_SALAWAT);
        }

        if (NotifPrefs.prayerOn(c)) {
            long lead = NotifPrefs.prayerLead(c) * 60000L;
            Calendar day = Calendar.getInstance();
            PrayerTimes.Method m = PrayerTimes.method(NotifPrefs.method(c), NotifPrefs.school(c));
            double lat = NotifPrefs.lat(c), lng = NotifPrefs.lng(c);
            long[] today = PrayerTimes.forDate(day, lat, lng, m);
            long bestAt = Long.MAX_VALUE; int bestI = 0;
            Calendar tomorrow = Calendar.getInstance();
            tomorrow.add(Calendar.DAY_OF_YEAR, 1);
            long[] next = null;
            for (int i = 0; i < PRAYER_INDEX.length; i++) {
                long at = today[PRAYER_INDEX[i]] - lead;
                if (at <= now) {
                    if (next == null) next = PrayerTimes.forDate(tomorrow, lat, lng, m);
                    at = next[PRAYER_INDEX[i]] - lead;
                }
                tried++;
                if (armExact(c, RC_PRAYER + i, at, "prayer:" + i)) ok++;
                if (at < bestAt) { bestAt = at; bestI = i; }
            }
            if (bestAt < Long.MAX_VALUE) {
                noteNext(c, bestAt, bestI);
                AlarmLog.arm(c, PRAYER_LABEL[Math.max(0, bestI)] + " " +
                        new java.text.SimpleDateFormat("d/M h:mm a", new java.util.Locale("ar", "EG"))
                                .format(new java.util.Date(bestAt)));
            }
        } else {
            for (int i = 0; i < PRAYER_INDEX.length; i++) cancel(c, RC_PRAYER + i);
            com.ebad.alrahman.BridgeDiag.ok("Adhan");
            com.ebad.alrahman.BridgeDiag.detail("Adhan", "التنبيهات مقفولة من الإعدادات");
        }

        AlarmLog.armed(c, ok > 0, ok + "/" + Math.max(1, tried) + (exact ? " دقيق" : " غير دقيق"));
        if (!exact) AlarmLog.fail(c, "exact-permission-denied");
    }

    /** اختبار من شاشة الأذان: نفس مسار المنبّه بالحرف، بعد ١٠ ثواني. */
    public static void armTest(Context c) {
        long at = System.currentTimeMillis() + 10000L;
        /* نفس مسار المنبّه الحقيقي: setAlarmClock → AlarmReceiver → AdhanService/قناة الإشعار */
        boolean ok = armExact(c, RC_TEST, at, "prayer:1");
        AlarmLog.armed(c, ok, ok ? "اختبار" : "اختبار فشل");
        AlarmLog.setStage(c, ok ? "armed" : "notarmed");
        if (ok) AlarmLog.arm(c, "اختبار بعد ١٠ ثواني");
        com.ebad.alrahman.BridgeDiag.ok("Adhan");
        com.ebad.alrahman.BridgeDiag.detail("Adhan", (ok ? "اختبار بعد ١٠ ثواني · " : "الاختبار فشل · ")
                + NotifPrefs.voiceFor(c, 1));
    }

    /** آخر منبّه اتسلّح — بيظهر في شاشة التشخيص عشان نعرف السبب من غير Logcat. */
    private static void noteNext(Context c, long at, int i) {
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("d/M · h:mm a", new java.util.Locale("ar", "EG"));
            com.ebad.alrahman.BridgeDiag.ok("Adhan");
            com.ebad.alrahman.BridgeDiag.detail("Adhan", "الجاي: " + PRAYER_LABEL[Math.max(0, i)] + " · "
                    + f.format(new java.util.Date(at)) + " · " + NotifPrefs.voiceFor(c, Math.max(0, i)));
        } catch (Throwable ignored) {}
    }

    private static long guardAt(long now) {
        Calendar t = Calendar.getInstance();
        t.set(Calendar.HOUR_OF_DAY, 0);
        t.set(Calendar.MINUTE, 5);
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        long at = t.getTimeInMillis();
        if (at <= now) at += 24L * 3600000L;
        return at;
    }

    public static void cancelAll(Context c) {
        for (int rc = RC_ADHKAR_MORNING; rc <= RC_ADHKAR_EVENING; rc++) cancel(c, rc);
        for (int i = 0; i < PRAYER_INDEX.length; i++) cancel(c, RC_PRAYER + i);
        cancel(c, RC_TEST);
        cancel(c, RC_SALAWAT);
        cancel(c, RC_GUARD);
    }

    private static void cancel(Context c, int requestCode) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.cancel(pending(c, requestCode, null));
        } catch (Throwable ignored) {}
    }

    /** Next occurrence of a wall-clock time (minutes after local midnight). */
    private static long nextClock(Context c, int minutesOfDay, long now) {
        Calendar t = Calendar.getInstance();
        t.set(Calendar.HOUR_OF_DAY, minutesOfDay / 60);
        t.set(Calendar.MINUTE, minutesOfDay % 60);
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        long at = t.getTimeInMillis();
        if (at <= now) at += 24L * 3600000L;
        return at;
    }

    /**
     * Prayer alert. Tries a real alarm clock first; if the exact-alarm permission is missing or
     * the call is refused, it falls back to an inexact wake-up that still fires (a few minutes
     * late) instead of leaving the user with nothing.
     */
    private static boolean armExact(Context c, int requestCode, long at, String kind) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) { AlarmLog.fail(c, "alarm:noservice"); return false; }
        if (at <= System.currentTimeMillis()) return false;
        PendingIntent fire = pending(c, requestCode, kind);
        PendingIntent show = PendingIntent.getActivity(c, requestCode,
                new Intent(c, com.ebad.alrahman.MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, show), fire);
            return true;
        } catch (Throwable t) {
            /* الأغلب: SecurityException — إذن المنبهات الدقيقة مش ممنوح */
            AlarmLog.fail(c, "exact:" + t.getClass().getSimpleName());
            return armInexact(c, requestCode, at, kind);
        }
    }

    /**
     * تذكير مش منبّه منبهة: setExactAndAllowWhileIdle مش بيحط أيقونة منبّه في شريط الحالة
     * زي setAlarmClock، وده المطلوب لتذكير كل عشر دقايق. لو الإذن ناقص بيرجع لجدولة عادية.
     */
    private static boolean armPrecise(Context c, int requestCode, long at, String kind) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null || at <= System.currentTimeMillis()) return false;
        PendingIntent fire = pending(c, requestCode, kind);
        try {
            if (Build.VERSION.SDK_INT >= 23) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire);
            else am.setExact(AlarmManager.RTC_WAKEUP, at, fire);
            return true;
        } catch (Throwable t) {
            AlarmLog.fail(c, "precise:" + t.getClass().getSimpleName());
            return armInexact(c, requestCode, at, kind);
        }
    }

    /** Adhkar reminder / exact-alarm fallback: inexact wake-up, no permission needed. */
    private static boolean armInexact(Context c, int requestCode, long at, String kind) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null || at <= System.currentTimeMillis()) return false;
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(c, requestCode, kind));
            return true;
        } catch (Throwable t) {
            AlarmLog.fail(c, "inexact:" + t.getClass().getSimpleName());
            return false;
        }
    }

    private static PendingIntent pending(Context c, int requestCode, String kind) {
        Intent i = new Intent(c, AlarmReceiver.class);
        i.setAction("com.ebad.alrahman.notif.FIRE");
        if (kind != null) i.putExtra("kind", kind);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, requestCode, i, flags);
    }

    /** حالة التسليح للجسر: {exact, armed, detail, log}. */
    public static String stateJson(Context c) {
        boolean exact = ExactAlarms.can(c);
        boolean armed = AlarmLog.isArmed(c);
        String detail = AlarmLog.armDetail(c);
        String log = AlarmLog.summary(c);
        return "{\"exact\":" + exact + ",\"armed\":" + armed
                + ",\"stage\":\"" + esc(AlarmLog.stage(c)) + "\",\"stageText\":\"" + esc(AlarmLog.stageText(c)) + "\""
                + ",\"salawat\":" + NotifPrefs.salawatOn(c) + ",\"salawatMin\":" + NotifPrefs.salawatMin(c)
                + ",\"detail\":\"" + esc(detail) + "\",\"log\":\"" + esc(log) + "\"}";
    }

    private static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '"' || ch == '\\') b.append('\\').append(ch);
            else if (ch == '\n') b.append(' ');
            else b.append(ch);
        }
        return b.toString();
    }
}
