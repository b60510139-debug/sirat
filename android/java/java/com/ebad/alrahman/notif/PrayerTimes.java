package com.ebad.alrahman.notif;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * Offline prayer times. No network, no Android dependency.
 *
 * Method: Egyptian General Authority of Survey (Fajr 19.5 deg, Isha 17.5 deg), Asr by Shafi
 * (shadow factor 1). Default location used by the app is Hurghada, Egypt.
 *
 * Times are returned as epoch millis, computed in UTC and independent of the device's timezone
 * rules, so the same instant is produced whether Egypt is on standard or summer time.
 */
public final class PrayerTimes {

    public static final int FAJR = 0, SUNRISE = 1, DHUHR = 2, ASR = 3, MAGHRIB = 4, ISHA = 5;

    private static final double HORIZON = 0.833;

    /**
     * طريقة الحساب: نفس الزوايا اللي aladhan بيرجّعها لنفس رقم الطريقة، عشان المنبّه
     * يضرب في نفس الدقيقة اللي التطبيق بيعرضها. الأرقام مطابقة لطرق aladhan المتاحة في
     * شاشة الإعدادات.
     */
    public static final class Method {
        public final double fajr;         // درجات تحت الأفق
        public final double isha;         // درجات تحت الأفق، لما ishaMinutes = 0
        public final int ishaMinutes;     // > 0: العشاء = المغرب + كام دقيقة
        public final double maghribAngle; // > 0: المغرب بزاوية بدل الأفق المعتاد
        public final int asr;             // 1 = الجمهور، 2 = الحنفي

        Method(double fajr, double isha, int ishaMinutes, double maghribAngle, int asr) {
            this.fajr = fajr;
            this.isha = isha;
            this.ishaMinutes = ishaMinutes;
            this.maghribAngle = maghribAngle;
            this.asr = asr;
        }
    }

    /** method = رقم الطريقة زي ما بيتبعت لـ aladhan، school = 0 الجمهور / 1 الحنفي. */
    public static Method method(int id, int school) {
        int asr = school == 1 ? 2 : 1;
        switch (id) {
            case 0:  return new Method(16.0, 14.0, 0, 4.0, asr);   // الجعفرية / ليفا
            case 1:  return new Method(18.0, 18.0, 0, 0, asr);     // كراتشي
            case 2:  return new Method(15.0, 15.0, 0, 0, asr);     // أمريكا الشمالية
            case 3:  return new Method(18.0, 17.0, 0, 0, asr);     // رابطة العالم الإسلامي
            case 4:  return new Method(18.5, 0, 90, 0, asr);       // أم القرى
            case 7:  return new Method(17.7, 14.0, 0, 4.5, asr);   // طهران
            case 8:  return new Method(19.5, 0, 90, 0, asr);       // الخليج
            case 9:  return new Method(18.0, 17.5, 0, 0, asr);     // الكويت
            case 10: return new Method(18.0, 0, 90, 0, asr);       // قطر
            case 11: return new Method(20.0, 18.0, 0, 0, asr);     // سنغافورة
            case 13: return new Method(18.0, 17.0, 0, 0, asr);     // تركيا
            case 5:
            default: return new Method(19.5, 17.5, 0, 0, asr);     // الهيئة المصرية
        }
    }

    private PrayerTimes() {}

    /** Epoch millis for Fajr, Sunrise, Dhuhr, Asr, Maghrib, Isha on the local date held in cal. */
    public static long[] forDate(Calendar cal, double lat, double lng) {
        return forDate(cal, lat, lng, method(5, 0));
    }

    /** نفس الحساب بطريقة وموقع المستخدم. */
    public static long[] forDate(Calendar cal, double lat, double lng, Method meth) {
        Calendar noon = (Calendar) cal.clone();
        noon.set(Calendar.HOUR_OF_DAY, 12);
        noon.set(Calendar.MINUTE, 0);
        noon.set(Calendar.SECOND, 0);
        noon.set(Calendar.MILLISECOND, 0);

        Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.setTimeInMillis(noon.getTimeInMillis());
        int y = utc.get(Calendar.YEAR), m = utc.get(Calendar.MONTH) + 1, d = utc.get(Calendar.DAY_OF_MONTH);

        long midnight = utcMidnight(y, m, d);
        double jd0 = julian(y, m, d);

        long[] out = new long[6];
        out[DHUHR] = at(midnight, dhuhr(jd0, lng));
        out[FAJR] = at(midnight, angleTime(jd0, lat, lng, -meth.fajr, true));
        out[SUNRISE] = at(midnight, angleTime(jd0, lat, lng, -HORIZON, true));
        out[ASR] = at(midnight, asrTime(jd0, lat, lng, meth.asr));
        double maghribDeg = meth.maghribAngle > 0 ? meth.maghribAngle : HORIZON;
        out[MAGHRIB] = at(midnight, angleTime(jd0, lat, lng, -maghribDeg, false));
        if (meth.ishaMinutes > 0) {
            out[ISHA] = out[MAGHRIB] == Long.MIN_VALUE ? Long.MIN_VALUE : out[MAGHRIB] + meth.ishaMinutes * 60000L;
        } else {
            out[ISHA] = at(midnight, angleTime(jd0, lat, lng, -meth.isha, false));
        }
        return out;
    }

    /** Hour of the solar noon in UTC. */
    private static double dhuhr(double jd, double lng) {
        double t = 12.0 - lng / 15.0 - sun(jd + 0.5)[1];
        for (int i = 0; i < 2; i++) {
            t = 12.0 - lng / 15.0 - sun(jd + t / 24.0)[1];
        }
        return t;
    }

    /** Hour in UTC when the sun sits at the given altitude (degrees, negative = below horizon). */
    private static double angleTime(double jd, double lat, double lng, double altitude, boolean before) {
        double t = before ? 4.0 : 18.0;
        for (int i = 0; i < 3; i++) {
            double[] s = sun(jd + t / 24.0);
            double cosH = (dsin(altitude) - dsin(lat) * dsin(s[0])) / (dcos(lat) * dcos(s[0]));
            if (cosH > 1.0 || cosH < -1.0) return Double.NaN;
            double h = Math.toDegrees(Math.acos(cosH)) / 15.0;
            double noon = 12.0 - lng / 15.0 - s[1];
            t = before ? noon - h : noon + h;
        }
        return t;
    }

    /** Hour in UTC of Asr, Shafi school: shadow length equals the object plus its noon shadow. */
    private static double asrTime(double jd, double lat, double lng, int factor) {
        double t = 15.0;
        for (int i = 0; i < 3; i++) {
            double[] s = sun(jd + t / 24.0);
            double x = factor + Math.tan(Math.toRadians(Math.abs(lat - s[0])));
            double altitude = Math.toDegrees(Math.atan(1.0 / x));
            double cosH = (dsin(altitude) - dsin(lat) * dsin(s[0])) / (dcos(lat) * dcos(s[0]));
            if (cosH > 1.0 || cosH < -1.0) return Double.NaN;
            double h = Math.toDegrees(Math.acos(cosH)) / 15.0;
            double noon = 12.0 - lng / 15.0 - s[1];
            t = noon + h;
        }
        return t;
    }

    /** Returns {declination in degrees, equation of time in hours} for a Julian day. */
    private static double[] sun(double jd) {
        double d = jd - 2451545.0;
        double g = fix(357.529 + 0.98560028 * d);
        double q = fix(280.459 + 0.98564736 * d);
        double l = fix(q + 1.915 * dsin(g) + 0.020 * dsin(2 * g));
        double e = 23.439 - 0.00000036 * d;
        double ra = fixHour(Math.toDegrees(Math.atan2(dcos(e) * dsin(l), dcos(l))) / 15.0);
        double decl = Math.toDegrees(Math.asin(dsin(e) * dsin(l)));
        return new double[]{decl, q / 15.0 - ra};
    }

    /**
     * Rounds up to the next whole minute, so an alert never lands before the actual time.
     * The aladhan API reports times the same way, which keeps the two in step.
     */
    private static long at(long midnightUtc, double hours) {
        if (Double.isNaN(hours)) return Long.MIN_VALUE;
        return midnightUtc + (long) Math.ceil(hours * 60.0) * 60000L;
    }

    private static long utcMidnight(int y, int m, int d) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        c.clear();
        c.set(y, m - 1, d, 0, 0, 0);
        return c.getTimeInMillis();
    }

    private static double julian(int y, int m, int d) {
        if (m <= 2) { y -= 1; m += 12; }
        int a = y / 100;
        int b = 2 - a + a / 4;
        return Math.floor(365.25 * (y + 4716)) + Math.floor(30.6001 * (m + 1)) + d + b - 1524.5;
    }

    private static double dsin(double deg) { return Math.sin(Math.toRadians(deg)); }
    private static double dcos(double deg) { return Math.cos(Math.toRadians(deg)); }
    private static double fix(double a) { a = a - 360.0 * Math.floor(a / 360.0); return a < 0 ? a + 360.0 : a; }
    private static double fixHour(double a) { a = a - 24.0 * Math.floor(a / 24.0); return a < 0 ? a + 24.0 : a; }
}
