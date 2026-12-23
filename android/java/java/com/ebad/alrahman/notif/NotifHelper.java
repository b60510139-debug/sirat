package com.ebad.alrahman.notif;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Build;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Channels and notifications.
 *
 * The sound lives on the channel on Android 8+, so there is one channel per sound. Changing the
 * sound means posting on a different channel; that is why they are separate ids rather than one
 * channel whose sound is edited (Android ignores sound edits on an existing channel).
 */
public final class NotifHelper {

    /* [_v2] أندرويد ما بيغيّرش صوت قناة اتخلقت خلاص، فالقنوات القديمة على أجهزة
       المستخدمين فضلت بصوت قديم (تكبير) مهما غيّرنا الكود. الإصدار الجديد بيخلق
       قنوات جديدة بنفس الأسماء + _v2، والقديمة بتتمسح. */
    public static final String CH_PRAYER_ADHAN = "ebad_prayer_adhan_v2";
    public static final String CH_PRAYER_TAKBIR = "ebad_prayer_takbir_v2";
    public static final String CH_ADHKAR_CHIME = "ebad_adhkar_chime_v2";
    public static final String CH_ADHKAR_TAKBIR = "ebad_adhkar_takbir_v2";
    /** أذكار بصوت: قناة لكل واحدة، لأن صوت القناة مش بيتغيّر بعد إنشائها. */
    public static final String CH_ADHKAR_SABAH = "ebad_adhkar_sabah_v2";
    public static final String CH_ADHKAR_MASAA = "ebad_adhkar_masaa_v2";
    /** قناة صامتة لخدمة تشغيل الأذان: الصوت بيطلع من MediaPlayer مش من الإشعار. */
    public static final String CH_ADHAN_PLAY = "ebad_adhan_play_v2";
    /** قناة الأذان اللي بتفتح الشاشة: أهمية عالية (شرط الـfull-screen intent) ومن غير صوت. */
    public static final String CH_ADHAN_SCREEN = "ebad_adhan_screen_v2";

    /** القنوات القديمة بأصواتها القديمة — بتتمسح مرة واحدة عند الفتح. */
    private static final String[] OLD_CHANNELS = {
        "ebad_prayer_adhan", "ebad_prayer_takbir", "ebad_adhkar_chime", "ebad_adhkar_takbir",
        "ebad_adhkar_sabah", "ebad_adhkar_masaa", "ebad_adhan_play", "ebad_adhan_screen"};

    private NotifHelper() {}

    public static void ensureChannels(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        for (String old : OLD_CHANNELS) {
            try { nm.deleteNotificationChannel(old); } catch (Throwable ignored) {}
        }
        create(nm, CH_PRAYER_ADHAN, "تنبيهات الصلاة — نغمة طويلة", raw(c, "adhan"), AudioAttributes.USAGE_ALARM);
        create(nm, CH_PRAYER_TAKBIR, "تنبيهات الصلاة — نغمة قصيرة", raw(c, "takbir"), AudioAttributes.USAGE_ALARM);
        create(nm, CH_ADHKAR_CHIME, "أذكار الصباح والمساء — نغمة", raw(c, "adhkar_chime"), AudioAttributes.USAGE_NOTIFICATION);
        create(nm, CH_ADHKAR_TAKBIR, "أذكار الصباح والمساء — نغمة قصيرة", raw(c, "takbir"), AudioAttributes.USAGE_NOTIFICATION);
        create(nm, CH_ADHKAR_SABAH, "أذكار الصباح — صوت", raw(c, "adhkar_sabah"), AudioAttributes.USAGE_NOTIFICATION);
        create(nm, CH_ADHKAR_MASAA, "أذكار المساء — صوت", raw(c, "adhkar_masaa"), AudioAttributes.USAGE_NOTIFICATION);
        silent(nm, CH_ADHAN_PLAY, "تشغيل الأذان");
        high(nm, CH_ADHAN_SCREEN, "شاشة الأذان");
    }

    /** أهمية عالية عشان full-screen intent يشتغل، بس من غير صوت ولا اهتزاز. */
    private static void high(NotificationManager nm, String id, String name) {
        NotificationChannel ch = new NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription(name);
        ch.setSound(null, null);
        ch.enableVibration(false);
        ch.setShowBadge(false);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ch);
    }

    /** قناة منخفضة الأهمية وصامتة: الإشعار بتاع الخدمة بس، مفيش صوت عليه. */
    private static void silent(NotificationManager nm, String id, String name) {
        NotificationChannel ch = new NotificationChannel(id, name, NotificationManager.IMPORTANCE_LOW);
        ch.setDescription(name);
        ch.setSound(null, null);
        ch.enableVibration(false);
        ch.setShowBadge(false);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ch);
    }

    private static void create(NotificationManager nm, String id, String name, Uri sound, int usage) {
        NotificationChannel ch = new NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription(name);
        if (sound != null) {
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            ch.setSound(sound, attrs);
        }
        ch.enableVibration(true);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ch);
    }

    /** Resolves res/raw/<name> by name so this file does not depend on the generated R class. */
    static Uri raw(Context c, String name) {
        int id = c.getResources().getIdentifier(name, "raw", c.getPackageName());
        if (id == 0) return null;
        return Uri.parse("android.resource://" + c.getPackageName() + "/" + id);
    }

    /**
     * تنبيه الصلاة.
     *
     * الصوت المختار: أذان كامل → خدمة تشغيل (MediaPlayer على ستريم المنبه، الأذان كامل
     * وبيقف لوحده). «تكبير قصير» → صوت على قناة الإشعار زي الأول.
     * لو الخدمة ما اشتغلتش لأي سبب، بيرجع ينبّه على قناة النغمة القديمة عشان التنبيه
     * ما يبقاش صامت.
     */
    public static void showPrayer(Context c, int prayerIndex) {
        String sound;
        if (prayerIndex == 0) {
            /* الفجر: أذان فجر متأكّد إن فيه «الصلاة خير من النوم»؛ لو فيه واحد بس فهو ده */
            java.util.List<AdhanVoices.FajrOption> fo = AdhanVoices.fajrOptions(c);
            sound = fo.isEmpty() ? NotifPrefs.voiceFor(c, 0) : fo.get(0).id;
        } else {
            sound = NotifPrefs.voiceFor(c, prayerIndex);
        }
        if (!AdhanVoices.SHORT.equals(sound) && AdhanVoices.rawFor(c, sound, prayerIndex == 0) != null) {
            if (AdhanService.startAdhan(c, sound, prayerIndex)) {
                AlarmLog.fire(c, "service:" + sound);
                AlarmLog.setStage(c, "service");
                return;
            }
            /* الخدمة اترفضت (قيود الخلفية): بنشغّل الأذان من قناة إشعار صوتها هو الأذان */
            AlarmLog.fail(c, "service refused — loud channel");
            AlarmLog.setStage(c, "refused");
            showPrayerLoud(c, prayerIndex, sound);
            AlarmLog.fire(c, "loud-channel:" + sound);
            return;
        }
        showPrayerFallback(c, prayerIndex);
    }

    /** التنبيه من غير خدمة تشغيل: نغمة قصيرة، أو نغمة القناة القديمة كشبكة أمان. */
    /**
     * شبكة أمان: إشعار على قناة صوتها هو الأذان المختار نفسه.
     * النظام بيشغّل صوت القناة حتى لو منعنا من تشغيل خدمة في المقدمة.
     */
    public static void showPrayerLoud(Context c, int prayerIndex, String voiceId) {
        String rawName = AdhanVoices.rawFor(c, voiceId, prayerIndex == 0);
        if (rawName == null) { showPrayerFallback(c, prayerIndex); return; }
        String ch = loudChannel(c, rawName, voiceId);
        String label = (prayerIndex >= 0 && prayerIndex < NotifScheduler.PRAYER_LABEL.length)
                ? NotifScheduler.PRAYER_LABEL[prayerIndex] : "";
        String when = new SimpleDateFormat("h:mm a", new Locale("ar", "EG")).format(new Date());
        post(c, ch, 500 + Math.max(0, prayerIndex),
                "حان الآن وقت صلاة " + label,
                "الغردقة · " + when + " · اضغط لفتح التطبيق",
                AudioAttributes.USAGE_ALARM, Notification.CATEGORY_ALARM,
                screenIntent(c, prayerIndex, label, when));
    }

    /** قناة لكل صوت: الصوت بيتحدد وقت إنشاء القناة، فمينفعش تتغيّر بعد كده. */
    private static String loudChannel(Context c, String rawName, String voiceId) {
        String id = "ebad_adhan_loud_" + (voiceId == null ? "x" : voiceId) + "_v1";
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && nm.getNotificationChannel(id) == null) {
                NotificationChannel ch = new NotificationChannel(id, "أذان — صوت مضمون", NotificationManager.IMPORTANCE_HIGH);
                ch.setDescription("بيتشغّل لما النظام يمنع تشغيل خدمة الأذان في الخلفية");
                Uri u = raw(c, rawName);
                if (u != null) {
                    ch.setSound(u, new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build());
                }
                ch.enableVibration(true);
                ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
                nm.createNotificationChannel(ch);
            }
        }
        return id;
    }

    /** [1.61] نفس شاشة الأذان اللي بتفتح من إشعار الخدمة، للمسار البديل. */
    private static Intent screenIntent(Context c, int prayerIndex, String label, String when) {
        Intent scr = new Intent(c, AdhanActivity.class);
        String name = (prayerIndex >= 0 && prayerIndex < NotifScheduler.PRAYER_LABEL.length)
                ? NotifScheduler.PRAYER_LABEL[prayerIndex] : "الصلاة";
        scr.putExtra(AdhanActivity.EXTRA_PRAYER, name);
        scr.putExtra(AdhanActivity.EXTRA_VOICE, label == null ? "" : label);
        scr.putExtra(AdhanActivity.EXTRA_TIME, when == null ? "" : when);
        scr.putExtra(AdhanActivity.EXTRA_FALLBACK, true);
        scr.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return scr;
    }

    public static void showPrayerFallback(Context c, int prayerIndex) {
        try { if (!"refused".equals(AlarmLog.stage(c))) AlarmLog.setStage(c, "fallback"); } catch (Throwable ignored) {}
        String label = (prayerIndex >= 0 && prayerIndex < NotifScheduler.PRAYER_LABEL.length)
                ? NotifScheduler.PRAYER_LABEL[prayerIndex] : "";
        String channel = AdhanVoices.SHORT.equals(NotifPrefs.voiceFor(c, Math.max(0, prayerIndex))) ? CH_PRAYER_TAKBIR : CH_PRAYER_ADHAN;
        String when = new SimpleDateFormat("h:mm a", new Locale("ar", "EG")).format(new Date());
        post(c, channel, 300 + Math.max(0, prayerIndex),
                "حان الآن وقت صلاة " + label,
                "الغردقة · " + when + " · اضغط لفتح التطبيق",
                AudioAttributes.USAGE_ALARM, Notification.CATEGORY_ALARM,
                screenIntent(c, prayerIndex, label, when));
    }

    public static void showAdhkar(Context c, boolean morning) {
        String snd = NotifPrefs.adhkarSound(c);
        String channel;
        if ("takbir".equals(snd)) channel = CH_ADHKAR_TAKBIR;
        else if ("chime".equals(snd)) channel = CH_ADHKAR_CHIME;
        else channel = morning ? CH_ADHKAR_SABAH : CH_ADHKAR_MASAA;   // الافتراضي: صوت بيقول أذكار الصباح/المساء
        post(c, channel, morning ? 401 : 402,
                morning ? "أذكار الصباح" : "أذكار المساء",
                "وقت " + (morning ? "أذكار الصباح" : "أذكار المساء") + " · اضغط لتقرأها",
                AudioAttributes.USAGE_NOTIFICATION, Notification.CATEGORY_REMINDER);
    }

    private static void post(Context c, String channel, int id, String title, String text, int usage, String category) {
        post(c, channel, id, title, text, usage, category, null);
    }

    /**
     * [1.61] نفس الإشعار، ولو fsiTarget مش null بيتحط عليه full-screen intent
     * عشان شاشة الأذان تفتح حتى في المسار البديل (لما خدمة التشغيل تترفض).
     */
    private static void post(Context c, String channel, int id, String title, String text, int usage,
                             String category, Intent fsiTarget) {
        ensureChannels(c);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        Intent open = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        if (open == null) open = new Intent();
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent tap = PendingIntent.getActivity(c, id, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(c, channel);
        } else {
            b = new Notification.Builder(c);
            String file = (CH_PRAYER_TAKBIR.equals(channel) || CH_ADHKAR_TAKBIR.equals(channel)) ? "takbir"
                    : (CH_ADHKAR_SABAH.equals(channel) ? "adhkar_sabah"
                    : (CH_ADHKAR_MASAA.equals(channel) ? "adhkar_masaa"
                    : (channel.startsWith("ebad_adhkar") ? "adhkar_chime" : "adhan")));
            Uri sound = raw(c, file);
            if (sound != null) {
                b.setSound(sound, new AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build());
            }
            b.setPriority(Notification.PRIORITY_HIGH);
        }
        b.setSmallIcon(icon(c))
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setCategory(category)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setContentIntent(tap);
        if (Build.VERSION.SDK_INT >= 21) b.setShowWhen(true);
        if (fsiTarget != null) {
            PendingIntent fsi = PendingIntent.getActivity(c, id + 1000, fsiTarget,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            b.setFullScreenIntent(fsi, true);
        }
        nm.notify(id, b.build());
    }

    /** Prefers a white status-bar icon if the project adds one, otherwise the launcher icon. */
    public static int iconId(Context c) { return icon(c); }

    private static int icon(Context c) {
        int id = c.getResources().getIdentifier("ic_stat_bell", "drawable", c.getPackageName());
        if (id != 0) return id;
        return c.getApplicationInfo().icon;
    }
}
