package com.ebad.alrahman.notif;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * سجل صغير بيحفظ آخر تسليح وآخر ضربة وسبب آخر فشل — عشان نعرف من تليفون المستخدم
 * إيه اللي حصل، بدل ما نستنى Logcat مش موجود.
 */
public final class AlarmLog {

    private static final String P = "ebad_alarm_log";

    private AlarmLog() {}

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(P, Context.MODE_PRIVATE);
    }

    public static void arm(Context c, String detail) {
        try { sp(c).edit().putLong("arm_at", System.currentTimeMillis())
                .putString("arm_detail", detail == null ? "" : detail).apply(); } catch (Throwable ignored) {}
    }

    public static void fire(Context c, String kind) {
        try { sp(c).edit().putLong("fire_at", System.currentTimeMillis())
                .putString("fire_kind", kind == null ? "" : kind).apply(); } catch (Throwable ignored) {}
    }

    public static void fail(Context c, String why) {
        try { sp(c).edit().putLong("fail_at", System.currentTimeMillis())
                .putString("fail_why", why == null ? "" : why).apply(); } catch (Throwable ignored) {}
    }

    public static long armAt(Context c) { try { return sp(c).getLong("arm_at", 0); } catch (Throwable t) { return 0; } }
    public static long fireAt(Context c) { try { return sp(c).getLong("fire_at", 0); } catch (Throwable t) { return 0; } }
    public static long failAt(Context c) { try { return sp(c).getLong("fail_at", 0); } catch (Throwable t) { return 0; } }
    public static String armDetail(Context c) { try { return sp(c).getString("arm_detail", ""); } catch (Throwable t) { return ""; } }
    public static String fireKind(Context c) { try { return sp(c).getString("fire_kind", ""); } catch (Throwable t) { return ""; } }
    public static String failWhy(Context c) { try { return sp(c).getString("fail_why", ""); } catch (Throwable t) { return ""; } }

    /**
     * [1.61] آخر خطوة وصلها المنبّه في السلسلة. الشاشة بتقراها عشان تقول للمستخدم
     * بالعربي فين الوقفة بالظبط بدل «مش شغال».
     * armed → fired → service → playing، أو refused / fallback / audiofail.
     */
    public static void setStage(Context c, String stage) {
        try { sp(c).edit().putLong("stage_at", System.currentTimeMillis())
                .putString("stage", stage == null ? "" : stage).apply(); } catch (Throwable ignored) {}
    }

    public static String stage(Context c) { try { return sp(c).getString("stage", ""); } catch (Throwable t) { return ""; } }

    public static long stageAt(Context c) { try { return sp(c).getLong("stage_at", 0); } catch (Throwable t) { return 0; } }

    /** ترجمة الخطوة لجملة عربية واحدة قصيرة. */
    public static String stageText(Context c) {
        String st = stage(c);
        if (st == null || st.length() == 0) return "لسه ما اتجرّبش";
        if (st.equals("armed")) return "المنبّه اتسلّح — مستني وقت الضرب";
        if (st.startsWith("fired")) return "المنبّه ضرب والريسيفر اشتغل";
        if (st.equals("service")) return "الخدمة اشتغلت — المفروض الصوت شغال";
        if (st.equals("playing")) return "الصوت شغال — لو مش سامع ارفع صوت المنبه";
        if (st.equals("refused")) return "النظام رفض خدمة الأذان";
        if (st.equals("fallback")) return "اشتغل على قناة الإشعار بدل الخدمة";
        if (st.equals("audiofail")) return "ملف الصوت مشتغلش";
        if (st.equals("notarmed")) return "المنبّه ما اتسلّحش";
        return st;
    }

    /** [1.61] هل آخر تسليح نجح؟ (بيتقرأ في شاشة التنبيهات عشان تعرض تحذير أحمر). */
    public static void armed(Context c, boolean ok, String detail) {
        try { sp(c).edit().putBoolean("arm_ok", ok)
                .putString("arm_state", detail == null ? "" : detail).apply(); } catch (Throwable ignored) {}
    }

    public static boolean isArmed(Context c) { try { return sp(c).getBoolean("arm_ok", false); } catch (Throwable t) { return false; } }

    public static String armState(Context c) { try { return sp(c).getString("arm_state", ""); } catch (Throwable t) { return ""; } }

    /** سطر جاهز لشاشة التشخيص. */
    public static String summary(Context c) {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("d/M h:mm a", new java.util.Locale("ar", "EG"));
        StringBuilder b = new StringBuilder();
        long a = armAt(c), fi = fireAt(c), fa = failAt(c);
        b.append("آخر تسليح: ").append(a > 0 ? f.format(new java.util.Date(a)) : "—");
        if (armDetail(c).length() > 0) b.append(" (").append(armDetail(c)).append(")");
        b.append(" · آخر ضربة: ").append(fi > 0 ? f.format(new java.util.Date(fi)) : "—");
        if (fireKind(c).length() > 0) b.append(" (").append(fireKind(c)).append(")");
        if (fa > 0 && fa >= a) b.append(" · آخر فشل: ").append(f.format(new java.util.Date(fa))).append(" — ").append(failWhy(c));
        return b.toString();
    }
}
