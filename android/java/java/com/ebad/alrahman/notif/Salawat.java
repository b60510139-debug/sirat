package com.ebad.alrahman.notif;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.media.AudioAttributes;

/**
 * تذكير الصلاة على النبي ﷺ.
 *
 * الفكرة: كل شوية إشعار قصير فيه صيغة صلاة على النبي أو تنبيه لطيف، بيتنقّل بينها بالترتيب
 * عشان ما يبقاش نفس السطر كل مرة. التذكير مش منبّه صوتي: إشعار صامت بيظهر في شريط
 * الإشعارات، من غير اهتزاز، وما بيفتحش شاشة.
 *
 * الجدولة: منبّه دقيق متسلسل (setExactAndAllowWhileIdle) كل ١٠/١٥/٣٠/٦٠ دقيقة، وكل ضربة
 * بتسلّح اللي بعدها. اخترنا ده بدل WorkManager لأن أقصر فترة عند WorkManager ١٥ دقيقة،
 * وبدل خدمة في المقدمة لأن التذكير مش صوت محتاج يفضل شغال.
 */
public final class Salawat {

    /**
     * قناتين مش قناة واحدة: أندرويد ما بيغيّرش صوت قناة اتخلقت خلاص، فلو النغمة موجودة
     * في البناء ده بنستخدم قناة صوتها النغمة، ولو مش موجودة (النسخة العامة) بنستخدم قناة
     * صامتة. القناتين ثابتتين — مفيش إعادة إنشاء بصوت مختلف.
     */
    public static final String CH_TONE = "ebad_salawat_tone_v1";
    public static final String CH_SILENT = "ebad_salawat_v1";
    private static final String RAW_TONE = "salawat_tone";

    /** أول واحدة هي كلام المستخدم نفسه: «يعم صلي ع النبي» بنبرة ودّية مش فصحى. */
    private static final String[] TEXTS = {
        "يعمّ صلّي على النبي ﷺ — دقيقة واحدة وترجع لشغلك",
        "صلّي على النبي ﷺ — الصلاة عليه راحة للقلب",
        "اللهم صلِّ وسلِّم على نبينا محمد ﷺ",
        "اللهم صلِّ على محمد وعلى آل محمد، كما صليت على إبراهيم وعلى آل إبراهيم، إنك حميد مجيد",
        "صلّ على النبي ﷺ — وافتكر خُلقه في تعاملك مع الناس",
        "أكتر من الصلاة على النبي ﷺ، وخصوصًا لما تكون مشغول أو زهقان"
    };

    private Salawat() {}

    public static int count() { return TEXTS.length; }

    public static String text(Context c, int index) {
        int i = index % TEXTS.length;
        if (i < 0) i += TEXTS.length;
        return TEXTS[i];
    }

    /** ملف النغمة في البناء ده؟ (النسخة العامة من غيرها) */
    public static boolean hasTone(Context c) {
        try { return c.getResources().getIdentifier(RAW_TONE, "raw", c.getPackageName()) != 0; }
        catch (Throwable t) { return false; }
    }

    public static String channel(Context c) { return hasTone(c) ? CH_TONE : CH_SILENT; }

    public static void ensureChannel(Context c) {
        if (android.os.Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        /* الصامتة دايمًا موجودة — عشان لو النغمة اتشالت ما يبقاش فيه قناة ناقصة */
        if (nm.getNotificationChannel(CH_SILENT) == null) {
            NotificationChannel ch = new NotificationChannel(CH_SILENT, "تذكير بالصلاة على النبي", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("إشعار قصير من غير صوت كل فترة تختارها");
            ch.setSound(null, null);
            ch.enableVibration(false);
            ch.setShowBadge(false);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            nm.createNotificationChannel(ch);
        }
        if (hasTone(c) && nm.getNotificationChannel(CH_TONE) == null) {
            NotificationChannel ch = new NotificationChannel(CH_TONE, "تذكير بالصلاة على النبي — بصوت", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("«يا عم صلّي على النبي» — نغمة قصيرة ثانيتين");
            android.net.Uri u = NotifHelper.raw(c, RAW_TONE);
            if (u != null) {
                ch.setSound(u, new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build());
            }
            ch.enableVibration(false);
            ch.setShowBadge(false);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            nm.createNotificationChannel(ch);
        }
    }

    /** بيبعت التذكير ويكمّل العدّاد للصيغة اللي بعدها. */
    public static void show(Context c) {
        ensureChannel(c);
        int i = NotifPrefs.salawatIndex(c);
        String body = text(c, i);
        NotifPrefs.setSalawatIndex(c, i + 1);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        android.content.Intent open = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        if (open == null) open = new android.content.Intent();
        open.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP);
        android.app.PendingIntent tap = android.app.PendingIntent.getActivity(c, 7100, open,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b;
        if (android.os.Build.VERSION.SDK_INT >= 26) b = new Notification.Builder(c, channel(c));
        else {
            b = new Notification.Builder(c);
            b.setPriority(Notification.PRIORITY_DEFAULT);
            android.net.Uri tu = hasTone(c) ? NotifHelper.raw(c, RAW_TONE) : null;
            if (tu != null) b.setSound(tu);
        }
        b.setSmallIcon(NotifHelper.iconId(c))
                .setContentTitle("صلّي على النبي ﷺ")
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setShowWhen(true)
                .setContentIntent(tap);
        /* كل ضربة إشعار جديد: لو حدّثنا نفس الـid النظام ممكن ما يشغّلش الصوت تاني */
        int nid = 7100 + (Math.abs(i) % 10);
        try {
            for (int k = 0; k < 10; k++) if (k != (nid - 7100)) nm.cancel(7100 + k);
        } catch (Throwable ignored) {}
        nm.notify(nid, b.build());
        AlarmLog.setStage(c, "salawat");
    }
}
