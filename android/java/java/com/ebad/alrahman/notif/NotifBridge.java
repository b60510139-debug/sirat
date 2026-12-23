package com.ebad.alrahman.notif;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.webkit.JavascriptInterface;

/**
 * The WebView bridge. Add it once in MainActivity:
 *
 *   webView.addJavascriptInterface(new NotifBridge(this), "AndroidNotif");
 *
 * Then the web app can call:
 *   AndroidNotif.openSettings()             open the native settings screen
 *   AndroidNotif.getState()                 {"prayer":true,"adhkar":true,"morning":600,"evening":960,"sound":"adhan"}
 *   AndroidNotif.setAdhkarTimes(600, 960)   minutes after midnight
 *   AndroidNotif.setEnabled(true, true)     prayer, adhkar
 *   AndroidNotif.setLocation(27.25, 33.81, 5, 0)  lat, lon, method, school — من شاشة المواقيت
 */
public class NotifBridge {

    private final Activity activity;
    private android.webkit.WebView web;

    public NotifBridge(Activity activity) {
        this.activity = activity;
    }

    /** الويب فيو اللي بنرجّع له نتيجة الموقع. بيتظبط من MainActivity. */
    public void attach(android.webkit.WebView wv) {
        this.web = wv;
    }

    /**
     * طلب موقع واحد تقريبي. بيرجّع فورًا "started" أو "denied"، والنتيجة بتوصل للصفحة على
     * window.__ebadLoc(lat, lon, accuracy) أو window.__ebadLocFail(reason).
     */
    @JavascriptInterface
    public String requestLocation() {
        final Activity a = activity;
        a.runOnUiThread(new Runnable() {
            @Override public void run() {
                com.ebad.alrahman.LocationHelper.request(a, new com.ebad.alrahman.LocationHelper.Callback() {
                    @Override public void ok(final double lat, final double lon, final float acc) {
                        boolean changed = NotifPrefs.setLocation(a, lat, lon, NotifPrefs.method(a), NotifPrefs.school(a));
                        if (changed) NotifScheduler.scheduleAll(a);
                        js("window.__ebadLoc&&window.__ebadLoc(" + lat + "," + lon + "," + acc + ")");
                    }
                    @Override public void fail(String reason) {
                        js("window.__ebadLocFail&&window.__ebadLocFail('" + reason + "')");
                    }
                });
            }
        });
        return "started";
    }

    private void js(final String code) {
        final android.webkit.WebView w = web;
        if (w == null) return;
        activity.runOnUiThread(new Runnable() {
            @Override public void run() {
                try { w.evaluateJavascript(code, null); } catch (Throwable ignored) {}
            }
        });
    }

    @JavascriptInterface
    public void openSettings() {
        activity.runOnUiThread(new Runnable() {
            @Override public void run() {
                activity.startActivity(new Intent(activity, NotifSettingsActivity.class));
            }
        });
    }

    @JavascriptInterface
    public String getState() {
        return "{\"prayer\":" + NotifPrefs.prayerOn(activity)
                + ",\"adhkar\":" + NotifPrefs.adhkarOn(activity)
                + ",\"morning\":" + NotifPrefs.morningMin(activity)
                + ",\"evening\":" + NotifPrefs.eveningMin(activity)
                + ",\"sound\":\"" + NotifPrefs.prayerSound(activity) + "\""
                + ",\"lat\":" + NotifPrefs.lat(activity)
                + ",\"lon\":" + NotifPrefs.lng(activity)
                + ",\"method\":" + NotifPrefs.method(activity)
                + ",\"school\":" + NotifPrefs.school(activity) + "}";
    }

    @JavascriptInterface
    public void setAdhkarTimes(int morningMinutes, int eveningMinutes) {
        NotifPrefs.setMorningMin(activity, clamp(morningMinutes));
        NotifPrefs.setEveningMin(activity, clamp(eveningMinutes));
        NotifScheduler.scheduleAll(activity);
    }

    /**
     * المدينة وطريقة الحساب اللي المستخدم اختارها في الواجهة، عشان منبّه الأذان يحسب
     * عليها بدل الإحداثيات الثابتة. بيرجّع true لو اتغيّر حاجة وأعاد جدولة المنبهات.
     */
    @JavascriptInterface
    public boolean setLocation(double lat, double lon, int method, int school) {
        boolean changed = NotifPrefs.setLocation(activity, lat, lon, method, school);
        if (changed) NotifScheduler.scheduleAll(activity);
        return changed;
    }

    /** هل النظام سامح بالإشعارات؟ (أندرويد ١٣+ محتاج إذن صريح وإلا مفيش أي تنبيه بيوصل). */
    @JavascriptInterface
    public boolean notifEnabled() {
        try {
            NotificationManager nm = (NotificationManager) activity.getSystemService(Activity.NOTIFICATION_SERVICE);
            return nm == null || nm.areNotificationsEnabled();
        } catch (Throwable t) {
            return true;
        }
    }

    /** يطلب إذن الإشعارات بنافذة النظام (أندرويد ١٣+). */
    @JavascriptInterface
    public void requestNotifPermission() {
        try {
            activity.runOnUiThread(new Runnable() {
                @Override public void run() { NotifPermissions.requestNotifications(activity); }
            });
        } catch (Throwable t) {}
    }

    /** ملخص سجل المنبّهات لشاشة التشخيص: آخر تسليح، آخر ضربة، آخر فشل. */
    @android.webkit.JavascriptInterface
    public String alarmLog() {
        String t;
        try { t = AlarmLog.summary(activity); } catch (Throwable e) { return ""; }
        try { com.ebad.alrahman.BridgeDiag.detail("Adhan", t); } catch (Throwable ignored) {}
        return t;
    }

    /**
     * [1.61] حالة تسليح المنبهات للشاشة: {"exact":bool,"armed":bool,"detail":"..","log":".."}.
     * exact = إذن المنبهات الدقيقة ممنوح، armed = آخر تسليح نجح فعلاً.
     */
    @android.webkit.JavascriptInterface
    public String alarmState() {
        try { return NotifScheduler.stateJson(activity); } catch (Throwable t) { return "{}"; }
    }

    /** يفتح شاشة السماح بـ«المنبهات والتذكيرات». */
    @android.webkit.JavascriptInterface
    public void requestExactAlarm() {
        try {
            ExactAlarms.markAsked(activity);
            activity.runOnUiThread(new Runnable() {
                @Override public void run() { ExactAlarms.request(activity); }
            });
        } catch (Throwable t) {}
    }

    /* ---------- [1.61] تذكير الصلاة على النبي ﷺ ---------- */

    @android.webkit.JavascriptInterface
    public String salawatState() {
        try {
            return "{\"on\":" + NotifPrefs.salawatOn(activity)
                    + ",\"min\":" + NotifPrefs.salawatMin(activity)
                    + ",\"exempt\":" + batteryExempt()
                    + ",\"exact\":" + ExactAlarms.can(activity)
                    + ",\"tone\":" + Salawat.hasTone(activity) + "}";
        } catch (Throwable t) { return "{}"; }
    }

    @android.webkit.JavascriptInterface
    public void setSalawat(boolean on, int minutes) {
        NotifPrefs.setSalawatOn(activity, on);
        NotifPrefs.setSalawatMin(activity, minutes);
        try { NotifScheduler.scheduleAll(activity); } catch (Throwable t) {}
    }

    /** إعفاء من تحسين البطارية — أهم سبب بيخلي المنبّهات متضربش على تليفونات كتير. */
    @android.webkit.JavascriptInterface
    public boolean batteryExempt() {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) activity.getSystemService(android.content.Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(activity.getPackageName());
        } catch (Throwable t) { return false; }
    }

    @android.webkit.JavascriptInterface
    public void askBatteryExempt() {
        try {
            android.content.Intent i = new android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(android.net.Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(i);
        } catch (Throwable t) {
            try {
                activity.startActivity(new android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Throwable ignored) {}
        }
    }

    /**
     * [1.61] نتيجة الاختبار خطوة بخطوة: {"stage":"armed","text":"...","at":123,"exact":true}.
     * الشاشة بتقراها كل ثانية بعد ما المستخدم يدوس «جرّب الأذان».
     */
    @android.webkit.JavascriptInterface
    public String testState() {
        try {
            String st = AlarmLog.stage(activity);
            return "{\"stage\":\"" + st + "\",\"text\":\"" + AlarmLog.stageText(activity)
                    + "\",\"at\":" + AlarmLog.stageAt(activity) + ",\"exact\":" + ExactAlarms.can(activity) + "}";
        } catch (Throwable t) { return "{}"; }
    }

    /** اختبار الأذان فورًا (بعد ١٠ ثواني). */
    @JavascriptInterface
    public void testAdhan() {
        try { NotifScheduler.armTest(activity); } catch (Throwable t) {}
    }

    @JavascriptInterface
    public void setEnabled(boolean prayer, boolean adhkar) {
        NotifPrefs.setPrayerOn(activity, prayer);
        NotifPrefs.setAdhkarOn(activity, adhkar);
        NotifScheduler.scheduleAll(activity);
    }

    private static int clamp(int m) {
        return m < 0 ? 0 : (m > 1439 ? 1439 : m);
    }
}
