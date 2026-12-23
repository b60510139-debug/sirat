package com.ebad.alrahman.notif;

import android.content.Context;
import android.content.SharedPreferences;

/** Stored notification settings. Plain SharedPreferences, no libraries. */
public final class NotifPrefs {

    private static final String FILE = "ebad_notif";

    /** Default adhkar times the user picked: 10:00 for the morning, 16:00 for the evening. */
    public static final int DEFAULT_MORNING = 10 * 60;
    public static final int DEFAULT_EVENING = 16 * 60;

    private NotifPrefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static boolean prayerOn(Context c) { return sp(c).getBoolean("prayer_on", true); }
    public static void setPrayerOn(Context c, boolean v) { sp(c).edit().putBoolean("prayer_on", v).apply(); }

    public static boolean adhkarOn(Context c) { return sp(c).getBoolean("adhkar_on", true); }
    public static void setAdhkarOn(Context c, boolean v) { sp(c).edit().putBoolean("adhkar_on", v).apply(); }

    /** Minutes after local midnight. */
    public static int morningMin(Context c) { return sp(c).getInt("adhkar_morning", DEFAULT_MORNING); }
    public static void setMorningMin(Context c, int v) { sp(c).edit().putInt("adhkar_morning", v).apply(); }

    public static int eveningMin(Context c) { return sp(c).getInt("adhkar_evening", DEFAULT_EVENING); }
    public static void setEveningMin(Context c, int v) { sp(c).edit().putInt("adhkar_evening", v).apply(); }

    /* ---------- [1.61] تذكير الصلاة على النبي ﷺ ---------- */

    /** مفعّل؟ (افتراضي: مقفول لحد ما المستخدم يفتحه) */
    public static boolean salawatOn(Context c) { return sp(c).getBoolean("salawat_on", false); }
    public static void setSalawatOn(Context c, boolean v) { sp(c).edit().putBoolean("salawat_on", v).apply(); }

    /** الفترة بالدقايق: ١٠ / ١٥ / ٣٠ / ٦٠. الافتراضي ١٠. */
    public static int salawatMin(Context c) {
        int v = sp(c).getInt("salawat_min", 10);
        if (v != 10 && v != 15 && v != 30 && v != 60) v = 10;
        return v;
    }
    public static void setSalawatMin(Context c, int v) {
        if (v != 10 && v != 15 && v != 30 && v != 60) v = 10;
        sp(c).edit().putInt("salawat_min", v).apply();
    }

    public static int salawatIndex(Context c) { return sp(c).getInt("salawat_idx", 0); }
    public static void setSalawatIndex(Context c, int i) { sp(c).edit().putInt("salawat_idx", Math.max(0, i)).apply(); }

    /** مفاتيح الصلوات الخمس بالترتيب اللي بيستخدمه NotifScheduler. */
    public static final String[] PRAYER_KEYS = {"fajr", "dhuhr", "asr", "maghrib", "isha"};

    /**
     * صوت الصلاة رقم prayer (0 = الفجر).
     * الهجرة من 1.18: القيمة القديمة prayer_sound واحدة، فبتبقى قيمة الخمسة لحد ما المستخدم
     * يغيّر صلاة بنفسه. القيمة القديمة "adhan" بترجع أول صوت متاح في البناء ده.
     */
    public static String voiceFor(Context c, int prayer) {
        if (prayer < 0 || prayer >= PRAYER_KEYS.length) prayer = 0;
        String v = sp(c).getString("prayer_voice_" + PRAYER_KEYS[prayer], "");
        if (v != null && v.length() > 0 && AdhanVoices.byId(c, v) != null) return v;
        return legacySound(c);
    }

    public static void setVoiceFor(Context c, int prayer, String v) {
        if (prayer < 0 || prayer >= PRAYER_KEYS.length) return;
        sp(c).edit().putString("prayer_voice_" + PRAYER_KEYS[prayer], v).apply();
    }

    /** كل الصلوات على صوت واحد (زرار «نفس الصوت للخمسة»). الفجر ليه أذانه المتأكّد فمش بيتغيّر. */
    public static void setVoiceForAll(Context c, String v) {
        for (int i = 1; i < PRAYER_KEYS.length; i++) setVoiceFor(c, i, v);
    }

    /** القيمة القديمة (1.18) أو أول صوت متاح. */
    public static String legacySound(Context c) {
        String v = sp(c).getString("prayer_sound", "");
        if (AdhanVoices.SHORT.equals(v)) return v;
        if (v != null && v.length() > 0 && !"adhan".equals(v) && AdhanVoices.byId(c, v) != null) return v;
        for (AdhanVoices.Voice x : AdhanVoices.list(c)) {
            if (!x.isShort()) return x.id;
        }
        return AdhanVoices.SHORT;
    }

    /** للتوافق مع الكود القديم: صوت الصلاة الافتراضية (الفجر). */
    public static String prayerSound(Context c) { return voiceFor(c, 0); }

    public static void setPrayerSound(Context c, String v) { setVoiceForAll(c, v); }

    /**
     * صوت الأذكار: "voice" (الافتراضي — تسجيل بيقول «أذكار الصباح»/«أذكار المساء»)،
     * أو "chime" النغمة القديمة، أو "takbir". الافتراضي اتغيّر من "chime" لـ "voice"،
     * فأي تثبيت قديم من غير قيمة محفوظة هيسمع الصوت الجديد.
     */
    public static String adhkarSound(Context c) {
        String v = sp(c).getString("adhkar_sound", "voice");
        /* [v2] «voice» هي الافتراضي الصح: مقطع بيقول اسم الأذكار. القيم القديمة
           (takbir/chime) اتسابت من نسخ قديمة ومفيش واجهة بتغيّرها، فبنرجّعها للصوت. */
        if (!"voice".equals(v)) { sp(c).edit().putString("adhkar_sound", "voice").apply(); return "voice"; }
        return "voice";
    }
    public static void setAdhkarSound(Context c, String v) { sp(c).edit().putString("adhkar_sound", v).apply(); }

    /* ---------- مكان المستخدم وطريقة حسابه ---------- */

    /** الغردقة: بس لحد ما طبقة الويب تبلّغ بالمدينة اللي المستخدم اختارها. */
    public static final double DEFAULT_LAT = 27.2579, DEFAULT_LNG = 33.8116;
    public static final int DEFAULT_METHOD = 5, DEFAULT_SCHOOL = 0;

    public static double lat(Context c) { return num(sp(c).getString("loc_lat", ""), DEFAULT_LAT); }
    public static double lng(Context c) { return num(sp(c).getString("loc_lng", ""), DEFAULT_LNG); }
    public static int method(Context c) { return sp(c).getInt("loc_method", DEFAULT_METHOD); }
    public static int school(Context c) { return sp(c).getInt("loc_school", DEFAULT_SCHOOL); }

    /**
     * يحفظ المدينة وطريقة الحساب اللي المستخدم اختارها في الواجهة. بيرجّع true لو اتغيّر
     * حاجة، عشان اللي بينادي ما يعيدش جدولة المنبهات من غير داعي.
     */
    public static boolean setLocation(Context c, double lat, double lng, int method, int school) {
        if (Double.isNaN(lat) || Double.isNaN(lng) || Math.abs(lat) > 90 || Math.abs(lng) > 180) return false;
        String sl = fmt(lat), sn = fmt(lng);
        SharedPreferences s = sp(c);
        boolean changed = !sl.equals(s.getString("loc_lat", ""))
                || !sn.equals(s.getString("loc_lng", ""))
                || method != s.getInt("loc_method", DEFAULT_METHOD)
                || school != s.getInt("loc_school", DEFAULT_SCHOOL);
        if (!changed) return false;
        s.edit().putString("loc_lat", sl).putString("loc_lng", sn)
                .putInt("loc_method", method).putInt("loc_school", school).apply();
        return true;
    }

    /** من غير Locale.English الأرقام بتطلع بفاصلة عشرية عربية على أجهزة عربية. */
    private static String fmt(double v) { return String.format(java.util.Locale.US, "%.6f", v); }

    private static double num(String s, double def) {
        if (s == null || s.length() == 0) return def;
        try { return Double.parseDouble(s); } catch (NumberFormatException e) { return def; }
    }

    /** Minutes to fire the prayer alert before the calculated time. 0 to 10. */
    public static int prayerLead(Context c) { return sp(c).getInt("prayer_lead", 0); }
    public static void setPrayerLead(Context c, int v) { sp(c).edit().putInt("prayer_lead", v).apply(); }
}
