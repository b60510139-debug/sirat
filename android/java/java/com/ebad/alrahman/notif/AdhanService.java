package com.ebad.alrahman.notif;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * اللي بيشغّل الأذان نفسه.
 *
 * ليه service وMediaPlayer مش صوت على قناة الإشعار: صوت القناة إشعار، النظام بيقطعه،
 * المصنّعين بيحدّوا طوله، وبينتهي لما الإشعار يتشال. أذان من دقيقتين لأربع دقايق لازم
 * يتشغّل من مشغّل صوت حقيقي: خدمة في المقدمة، MediaPlayer على ستريم المنبه، وتركيز صوت.
 *
 * مفيش قناة لكل صوت: الصوت مش على القناة، فقناة واحدة صامتة منخفضة الأهمية كفاية،
 * وكل الأصوات بتتغيّر من غير أي قناة جديدة.
 *
 * الأذان بيتشغّل مرة واحدة كاملة وبيقف لوحده في الآخر — مفيش loop.
 */
public class AdhanService extends Service implements MediaPlayer.OnCompletionListener,
        MediaPlayer.OnErrorListener, AudioManager.OnAudioFocusChangeListener {

    public static final String ACTION_PLAY = "com.ebad.alrahman.adhan.PLAY";
    public static final String ACTION_STOP = "com.ebad.alrahman.adhan.STOP";
    public static final String EXTRA_VOICE = "voice";
    public static final String EXTRA_PRAYER = "prayer";     // -1 = سماع من الإعدادات
    public static final String EXTRA_PREVIEW = "preview";

    private static final int NOTIF_ID = 380;

    /** إيه اللي شغال دلوقتي — الجسر بيقراه عشان زرار السماع يعرف يبقى «إيقاف». */
    private static volatile String playingId = "";
    private static volatile boolean running = false;

    private MediaPlayer player;
    private AudioManager audio;
    private AudioFocusRequest focusRequest;
    private boolean paused;
    private int notifId = NOTIF_ID;

    /* ---------- اللي بينده من بره ---------- */

    public static String playingId() { return playingId; }

    /** الخدمة شغالة دلوقتي؟ (بنستخدمها عشان ما نقفلش التطبيق وهو بيشغّل أذان) */
    public static boolean isRunning() { return running; }

    public static boolean startAdhan(Context c, String voiceId, int prayerIndex) {
        return send(c, voiceId, prayerIndex, false);
    }

    public static boolean preview(Context c, String voiceId) {
        return send(c, voiceId, -1, true);
    }

    public static void stop(Context c) {
        try {
            Intent i = new Intent(c, AdhanService.class);
            i.setAction(ACTION_STOP);
            c.startService(i);
        } catch (Throwable t) {
            /* الخدمة مش شغالة أصلاً */
        }
    }

    private static boolean send(Context c, String voiceId, int prayerIndex, boolean preview) {
        try {
            Intent i = new Intent(c, AdhanService.class);
            i.setAction(ACTION_PLAY);
            i.putExtra(EXTRA_VOICE, voiceId);
            i.putExtra(EXTRA_PRAYER, prayerIndex);
            i.putExtra(EXTRA_PREVIEW, preview);
            if (Build.VERSION.SDK_INT >= 26) {
                try {
                    c.startForegroundService(i);
                    return true;
                } catch (Throwable t) {
                    /* أندرويد ١٢+ بيمنع بدء خدمة في المقدمة من الخلفية في حالات */
                    AlarmLog.fail(c, "fgs-start:" + t.getClass().getSimpleName());
                }
            }
            /* محاولة تانية: خدمة عادية — بتشتغل في نافذة السماح اللي بيدّيها المنبّه */
            try { c.startService(i); return true; }
            catch (Throwable t) {
                AlarmLog.fail(c, "svc-start:" + t.getClass().getSimpleName());
                return false;
            }
        } catch (Throwable t) {
            return false;
        }
    }

    /* ---------- الخدمة ---------- */

    @Override
    public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) { stopSelf(); return START_NOT_STICKY; }
        String action = intent.getAction();
        if (ACTION_STOP.equals(action)) { finish(); return START_NOT_STICKY; }
        if (!ACTION_PLAY.equals(action)) { finish(); return START_NOT_STICKY; }

        String voiceId = intent.getStringExtra(EXTRA_VOICE);
        int prayer = intent.getIntExtra(EXTRA_PRAYER, -1);
        boolean isPreview = intent.getBooleanExtra(EXTRA_PREVIEW, false);
        boolean fajr = prayer == 0;   // PRAYER_LABEL[0] = الفجر

        String raw = AdhanVoices.rawFor(this, voiceId, fajr);
        if (raw == null) { finish(); return START_NOT_STICKY; }

        Notification n = buildNotification(voiceId, prayer, isPreview);
        boolean foreground = false;
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIF_ID, n);
            }
            foreground = true;
        } catch (Throwable t) {
            /* أندرويد رفض خدمة في المقدمة من الخلفية: بنبعت التنبيه لوحده وبنشغّل الأذان برضه */
            com.ebad.alrahman.BridgeDiag.detail("AndroidAdhan", "fgs:" + t.getClass().getSimpleName());
            AlarmLog.fail(this, "startForeground:" + t.getClass().getSimpleName());
        }
        if (!foreground) {
            /* من غير خدمة في المقدمة: التنبيه بيتبعت لوحده، والصوت بيكمّل عادي */
            try {
                NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) nm.notify(NOTIF_ID, n);
            } catch (Throwable ignored) {}
        }

        if (!play(raw)) {
            AlarmLog.setStage(this, "audiofail");
            if (!isPreview) NotifHelper.showPrayerFallback(this, prayer);
            finish();
            return START_NOT_STICKY;
        }
        playingId = voiceId;
        running = true;
        AlarmLog.setStage(this, "playing");
        return START_NOT_STICKY;   // مش عايزين النظام يعيد التشغيل لوحده بعد ما يخلص
    }

    private boolean play(String raw) {
        release();
        int id = getResources().getIdentifier(raw, "raw", getPackageName());
        if (id == 0) return false;
        try {
            audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            boolean foc = requestFocus();   /* تركيز مرفوض ≠ أذان صامت */
            com.ebad.alrahman.BridgeDiag.detail("AndroidAdhan", "play:" + raw + (foc ? "" : " · focus مرفوض"));

            player = new MediaPlayer();
            player.setAudioAttributes(attributes());
            player.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
            android.content.res.AssetFileDescriptor afd = getResources().openRawResourceFd(id);
            try {
                player.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            } finally {
                try { afd.close(); } catch (Throwable t) {}
            }
            player.setLooping(false);              // الأذان بيتشغّل مرة واحدة، مفيش تكرار
            player.setOnCompletionListener(this);  // وبيقف لوحده في الآخر
            player.setOnErrorListener(this);
            player.prepare();
            player.start();
            paused = false;
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private AudioAttributes attributes() {
        return new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build();
    }

    private boolean requestFocus() {
        if (audio == null) return true;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                        .setAudioAttributes(attributes())
                        .setWillPauseWhenDucked(true)
                        .setOnAudioFocusChangeListener(this)
                        .build();
                return audio.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            }
            return audio.requestAudioFocus(this, AudioManager.STREAM_ALARM,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        } catch (Throwable t) {
            return true;   // من غير تركيز صوت أحسن من إن الأذان ما يتشغّلش
        }
    }

    private void abandonFocus() {
        if (audio == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                if (focusRequest != null) audio.abandonAudioFocusRequest(focusRequest);
            } else {
                audio.abandonAudioFocus(this);
            }
        } catch (Throwable t) {}
        focusRequest = null;
    }

    @Override
    public void onAudioFocusChange(int change) {
        if (player == null) return;
        try {
            if (change == AudioManager.AUDIOFOCUS_LOSS) {
                finish();
            } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                if (player.isPlaying()) { player.pause(); paused = true; }
            } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
                if (paused) { player.start(); paused = false; }
            } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                player.setVolume(0.2f, 0.2f);
            }
        } catch (Throwable t) {}
    }

    @Override
    public void onCompletion(MediaPlayer mp) { finish(); }

    @Override
    public boolean onError(MediaPlayer mp, int what, int extra) { finish(); return true; }

    private void release() {
        try { if (player != null) { player.reset(); player.release(); } } catch (Throwable t) {}
        player = null;
    }

    private void finish() {
        playingId = "";
        running = false;
        release();
        abandonFocus();
        try {
            if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE);
            else stopForeground(true);
        } catch (Throwable t) {}
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIF_ID);
        } catch (Throwable t) {}
        stopSelf();
    }

    @Override
    public void onDestroy() {
        playingId = "";
        running = false;
        release();
        abandonFocus();
        super.onDestroy();
    }

    /* ---------- الإشعار الصامت بتاع الخدمة ---------- */

    /** أرقام عربية-هندية مهما كان الـICU على الجهاز: ٥:١٢ ص مش 5:12 */
    private static String arabicDigits(String s) {
        if (s == null) return "";
        StringBuilder o = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            o.append(ch >= '0' && ch <= '9' ? (char) ('\u0660' + (ch - '0')) : ch);
        }
        return o.toString();
    }

    private Notification buildNotification(String voiceId, int prayer, boolean preview) {
        NotifHelper.ensureChannels(this);
        String label = AdhanVoices.labelFor(this, voiceId, prayer == 0);
        String title, text, when = "";
        if (preview) {
            title = "سماع: " + (label.length() > 0 ? label : "أذان");
            text = "بيقف لوحده في الآخر · دوس إيقاف عشان توقفه";
        } else {
            String name = (prayer >= 0 && prayer < NotifScheduler.PRAYER_LABEL.length)
                    ? NotifScheduler.PRAYER_LABEL[prayer] : "";
            title = name.length() > 0 ? "حان الآن وقت صلاة " + name : "حان الآن وقت الصلاة";
            when = arabicDigits(new SimpleDateFormat("h:mm a", new Locale("ar", "EG")).format(new Date()));
            text = "الغردقة · " + when + (label.length() > 0 ? " · " + label : "");
        }

        Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (open == null) open = new Intent();
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent tap = PendingIntent.getActivity(this, 1, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stop = new Intent(this, AdhanService.class);
        stop.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 2, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, preview ? NotifHelper.CH_ADHAN_PLAY : NotifHelper.CH_ADHAN_SCREEN);
        } else {
            b = new Notification.Builder(this);
            b.setPriority(preview ? Notification.PRIORITY_LOW : Notification.PRIORITY_HIGH);
        }
        b.setSmallIcon(NotifHelper.iconId(this))
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setCategory(Notification.CATEGORY_SERVICE)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setContentIntent(tap)
                .addAction(new Notification.Action.Builder(
                        android.graphics.drawable.Icon.createWithResource(this, NotifHelper.iconId(this)),
                        "إيقاف", stopPi).build());

        if (!preview) {
            /* الشاشة اللي بتفتح لوحدها. لو الإذن مش ممنوح، النظام بيعرض إشعار عادي
               والصوت بيكمّل زي ما هو — التنبيه ما بيضيعش. */
            Intent scr = new Intent(this, AdhanActivity.class);
            String name = (prayer >= 0 && prayer < NotifScheduler.PRAYER_LABEL.length)
                    ? NotifScheduler.PRAYER_LABEL[prayer] : "الصلاة";
            scr.putExtra(AdhanActivity.EXTRA_PRAYER, name);
            scr.putExtra(AdhanActivity.EXTRA_VOICE, label);
            scr.putExtra(AdhanActivity.EXTRA_TIME, when);
            scr.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent fsi = PendingIntent.getActivity(this, 3, scr,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            b.setFullScreenIntent(fsi, true);
        }
        return b.build();
    }
}
