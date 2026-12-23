package com.ebad.alrahman.notif;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * جسر شاشة «صوت الأذان» في الويب فيو:
 *
 *   AndroidAdhan.get()            {"sound":"husary","playing":"","voices":[{id,label,sub,secs,fajr,short}]}
 *   AndroidAdhan.select("husary") تحفظ الصوت المختار
 *   AndroidAdhan.preview("husary") تشغيل تجربة (بيقف لوحده، أو بـ stop)
 *   AndroidAdhan.stop()           توقف أي صوت شغال
 *
 * القائمة نفسها جاية من assets/adhan/voices.json، مش من الكود.
 */
public class AdhanBridge {

    private final Activity activity;

    public AdhanBridge(Activity activity) {
        this.activity = activity;
    }

    @JavascriptInterface
    public String get() {
        try {
            JSONObject o = new JSONObject();
            o.put("sound", NotifPrefs.prayerSound(activity));
            JSONObject map = new JSONObject();
            for (int i = 0; i < NotifPrefs.PRAYER_KEYS.length; i++) {
                map.put(NotifPrefs.PRAYER_KEYS[i], NotifPrefs.voiceFor(activity, i));
            }
            o.put("map", map);
            JSONArray fopts = new JSONArray();
            for (AdhanVoices.FajrOption f : AdhanVoices.fajrOptions(activity)) {
                JSONObject x = new JSONObject();
                x.put("id", f.id); x.put("label", f.label); x.put("secs", f.secs);
                fopts.put(x);
            }
            o.put("fajrOptions", fopts);
            o.put("playing", AdhanService.playingId());
            JSONArray arr = new JSONArray();
            for (AdhanVoices.Voice v : AdhanVoices.list(activity)) {
                JSONObject x = new JSONObject();
                x.put("id", v.id);
                x.put("label", v.label);
                x.put("sub", v.sub);
                x.put("secs", v.secs);
                x.put("fajr", v.hasFajr());
                x.put("short", v.isShort());
                arr.put(x);
            }
            o.put("voices", arr);
            return o.toString();
        } catch (Throwable t) {
            return "{}";
        }
    }

    /** select("dhuhr","husary") لصلاة واحدة، أو select("all","husary") لباقي الصلوات الأربعة. */
    @JavascriptInterface
    public void select(String prayer, String id) {
        if (AdhanVoices.byId(activity, id) == null) return;
        if (prayer == null || "all".equals(prayer)) { NotifPrefs.setVoiceForAll(activity, id); return; }
        for (int i = 0; i < NotifPrefs.PRAYER_KEYS.length; i++) {
            if (NotifPrefs.PRAYER_KEYS[i].equals(prayer)) { NotifPrefs.setVoiceFor(activity, i, id); return; }
        }
    }

    @JavascriptInterface
    public void preview(String id) {
        if (AdhanVoices.byId(activity, id) == null) return;
        AdhanService.preview(activity, id);
    }

    /** شاشة الأذان محتاجة USE_FULL_SCREEN_INTENT؛ من أندرويد ١٤ مش ممنوحة افتراضيًا. */
    @JavascriptInterface
    public boolean fsiAllowed() {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                NotificationManager nm = (NotificationManager) activity.getSystemService(Activity.NOTIFICATION_SERVICE);
                return nm != null && nm.canUseFullScreenIntent();
            }
        } catch (Throwable t) {}
        return true;
    }

    @JavascriptInterface
    public void openFsiSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                    Uri.parse("package:" + activity.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(i);
        } catch (Throwable t) {
            try { activity.startActivity(NotifPermissions.appNotificationSettings(activity)); } catch (Throwable t2) {}
        }
    }

    @JavascriptInterface
    public void stop() {
        AdhanService.stop(activity);
    }
}
