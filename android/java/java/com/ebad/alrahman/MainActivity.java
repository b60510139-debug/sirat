package com.ebad.alrahman;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;

public class MainActivity extends Activity {
  /** الصفحة اللي تتفتح لما اليوزر يدوس على الويدجت. */
  public static final String EXTRA_ROUTE = "route";

  private WebView wv;
  private com.ebad.alrahman.WebUpdate web;
  private PiperTts piper;
  private SpeechBridge speech;
  private TtsBridge tts;

  @Override
  protected void onCreate(Bundle b) {
    super.onCreate(b);
    wv = new WebView(this);
    WebSettings s = wv.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);
    s.setDatabaseEnabled(true);
    s.setAllowFileAccess(true);
    s.setAllowContentAccess(true);
    s.setAllowFileAccessFromFileURLs(true);
    s.setAllowUniversalAccessFromFileURLs(true);
    s.setMediaPlaybackRequiresUserGesture(false);
    s.setSupportZoom(false);
    s.setBuiltInZoomControls(false);
    s.setLoadWithOverviewMode(false);
    s.setUseWideViewPort(false);
    s.setCacheMode(WebSettings.LOAD_DEFAULT);
    wv.setBackgroundColor(0xFFFAF9F5);
    wv.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

    /* the WebView has no Web Speech API: recognition runs natively (see SpeechBridge) */
    speech = new SpeechBridge(this, wv);
    addBridge(wv, speech, "AndroidSpeech");
    addBridge(wv, new OpenBridge(this), "AndroidOpen");
    tts = new TtsBridge(this, wv);
    addBridge(wv, tts, "AndroidTTS");

    /* let the page use the mic if it ever asks for it through getUserMedia */
    wv.setWebChromeClient(new WebChromeClient() {
      /* موقع الويب فيو: بنسمح بس لو المستخدم وافق على الإذن التقريبي، وبنفس شاشة التبرير. */
      @Override
      public void onGeolocationPermissionsShowPrompt(final String origin,
              final android.webkit.GeolocationPermissions.Callback callback) {
        if (com.ebad.alrahman.LocationHelper.hasPermission(MainActivity.this)) {
          callback.invoke(origin, true, false);
          return;
        }
        com.ebad.alrahman.LocationHelper.request(MainActivity.this,
            new com.ebad.alrahman.LocationHelper.Callback() {
              @Override public void ok(double lat, double lon, float acc) { callback.invoke(origin, true, false); }
              @Override public void fail(String reason) { callback.invoke(origin, false, false); }
            });
      }

      @Override
      public void onPermissionRequest(final PermissionRequest request) {
        runOnUiThread(new Runnable() {
          @Override public void run() {
            boolean wantsAudio = false;
            for (String r : request.getResources()) {
              if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) wantsAudio = true;
            }
            if (wantsAudio) {
              boolean granted = Build.VERSION.SDK_INT < 23
                  || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
              if (granted) request.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
              else request.deny();
            } else {
              request.deny();
            }
          }
        });
      }
    });

    wv.setWebViewClient(new android.webkit.WebViewClient() {
      @Override public void onPageFinished(WebView view, String url) {
        try { com.ebad.alrahman.Insets.reapply(view); } catch (Throwable ignored) {}
        /* بديل navigator.geolocation: بيستخدم الطلب الأصلي التقريبي بدل ما يطلب FINE من الويب فيو. */
        view.evaluateJavascript(SHIM, null);
      }
    });

    String route = null;
    try { route = getIntent().getStringExtra(EXTRA_ROUTE); } catch (Throwable ignored) {}
    /* [1.66] محمّل الويب الذاتي: لو فيه نسخة محدّثة نحمّلها، وإلا المدمجة */
    try { web = new com.ebad.alrahman.WebUpdate(this); } catch (Throwable t) { web = null; }
    if (web != null) {
      try { web.onBoot(); web.applyPending(); } catch (Throwable t) {}
    }
    /* [1.67] مسار البدء ما يكراش أبدًا: أي فشل = الصفحة المدمجة */
    String embedded = "file:///android_asset/index.html" + (route == null ? "" : route);
    String target = embedded;
    try {
      String lp = (web != null) ? web.livePath() : null;
      if (lp != null && lp.startsWith("file://")) target = lp + (route == null ? "" : route);
    } catch (Throwable t) { target = embedded; }
    try { wv.loadUrl(target); }
    catch (Throwable t) {
      try { wv.loadUrl(embedded); } catch (Throwable t2) {}
    }
    if (web != null) {
      final com.ebad.alrahman.WebUpdate wu = web;
      new Thread(new Runnable() { @Override public void run() {
        try { wu.ensureBundle(); } catch (Throwable t) {}
        try { wu.check(); } catch (Throwable t) {}
      } }).start();
    }
    setContentView(wv);
    Insets.applyWeb(this, wv, true);

    /* [1.51] كل جسر بيتسجّل لوحده: أي فشل في واحد مايقفلش الباقي.
     * (١.٥٠ كان كله في try واحد، فأي استثناء في الإشعارات كان بيمنع
     *  AndroidStudio وAndroidPiper وAndroidAI من إنهم يتسجلوا خالص.) */
    try {
      com.ebad.alrahman.notif.NotifHelper.ensureChannels(this);
    } catch (Throwable t) { android.util.Log.w("EBAD", "notif channels: " + t); }
    try {
      com.ebad.alrahman.notif.NotifScheduler.scheduleAll(this);
    } catch (Throwable t) { android.util.Log.w("EBAD", "notif schedule: " + t); }
    try {
      /* [1.61] من أندرويد ١٢ من غير إذن «المنبهات والتذكيرات» مفيش أذان خالص.
         بنطلبه مرة واحدة بعد التثبيت، والشاشة كمان فيها زرار ليه. */
      com.ebad.alrahman.notif.ExactAlarms.askOnce(this);
    } catch (Throwable t) { android.util.Log.w("EBAD", "exact alarm: " + t); }
    try {
      /* أندرويد ١٣+: من غير إذن الإشعارات مفيش أي تنبيه بيوصل — فبنطلبه أول ما التطبيق يفتح */
      com.ebad.alrahman.notif.NotifPermissions.requestNotifications(this);
    } catch (Throwable t) { android.util.Log.w("EBAD", "notif perm: " + t); }

    /* الجسور المهمة الأول، وبعدها الإشعارات — عشان أي مشكلة هناك ما تأثرش على الويب */
    try { addBridge(wv, new com.ebad.alrahman.StudioBridge(this), "AndroidStudio"); }
    catch (Throwable t) { com.ebad.alrahman.BridgeDiag.fail("AndroidStudio", t); }
    try {
      piper = new PiperTts(this, wv);
      addBridge(wv, piper, "AndroidPiper");
    } catch (Throwable t) { piper = null; com.ebad.alrahman.BridgeDiag.fail("AndroidPiper", t); }
    try { addBridge(wv, new com.ebad.alrahman.ChatApi(this, wv), "AndroidAI"); }
    catch (Throwable t) { com.ebad.alrahman.BridgeDiag.fail("AndroidAI", t); }
    try { addBridge(wv, new com.ebad.alrahman.ChromeBridge(this), "AndroidChrome"); }
    catch (Throwable t) { com.ebad.alrahman.BridgeDiag.fail("AndroidChrome", t); }

    try {
      com.ebad.alrahman.notif.NotifBridge nb = new com.ebad.alrahman.notif.NotifBridge(this);
      nb.attach(wv);
      addBridge(wv, nb, "AndroidNotif");
    } catch (Throwable t) { com.ebad.alrahman.BridgeDiag.fail("AndroidNotif", t); }
    try { addBridge(wv, new com.ebad.alrahman.notif.AdhanBridge(this), "AndroidAdhan"); }
    catch (Throwable t) { com.ebad.alrahman.BridgeDiag.fail("AndroidAdhan", t); }
    /* [1.66] جسر محمّل الويب: AndroidWeb.ok(version) بعد الإقلاع + reset() للرجوع للمدمج */
    if (web != null) { try { addBridge(wv, web, "AndroidWeb"); }
      catch (Throwable t) { com.ebad.alrahman.BridgeDiag.fail("AndroidWeb", t); } }
    /* [1.63] فيديو اليوم: تنزيل الملف اليومي جوه التطبيق + تصدير نسخة للمعرض */
    try { addBridge(wv, new com.ebad.alrahman.Daily(this, wv), "AndroidDaily"); }
    catch (Throwable t) { com.ebad.alrahman.BridgeDiag.fail("AndroidDaily", t); }

    /* [1.52] جسر التشخيص نفسه — بيتسجل الآخر عشان مايتأثرش بفشل غيره */
    try { wv.addJavascriptInterface(new com.ebad.alrahman.BridgeDiag(this), "AndroidDiag"); }
    catch (Throwable t) { android.util.Log.w("EBAD", "bridge diag: " + t); }
  }

  /* [1.52] تسجيل جسر مع تسجيل النتيجة في BridgeDiag (نجح/فشل + السبب) */
  private void addBridge(android.webkit.WebView w, Object obj, String name) {
    try {
      w.addJavascriptInterface(obj, name);
      com.ebad.alrahman.BridgeDiag.ok(name);
    } catch (Throwable t) {
      com.ebad.alrahman.BridgeDiag.fail(name, t);
      android.util.Log.w("EBAD", "bridge " + name + ": " + t);
    }
  }

  @Override
  public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
    super.onRequestPermissionsResult(requestCode, permissions, grantResults);
    com.ebad.alrahman.LocationHelper.onPermissionResult(this, requestCode, permissions, grantResults);
    if (speech != null) speech.onRequestPermissionsResult(requestCode, permissions, grantResults);
    if (requestCode == com.ebad.alrahman.notif.NotifPermissions.REQ_NOTIFICATIONS) {
      boolean ok = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
      try { if (wv != null) wv.evaluateJavascript("window.__notifPerm&&window.__notifPerm(" + ok + ")", null); } catch (Throwable ignored) {}
      try { com.ebad.alrahman.notif.NotifScheduler.scheduleAll(this); } catch (Throwable ignored) {}
    }
  }

  @Override
  protected void onNewIntent(android.content.Intent intent) {
    super.onNewIntent(intent);
    setIntent(intent);
    try {
      String r = intent.getStringExtra(EXTRA_ROUTE);
      if (r != null && wv != null) wv.evaluateJavascript("location.hash='" + r + "'", null);
    } catch (Throwable ignored) {}
  }

  /**
   * شيم صغير بيتحقن في الصفحة: بيحوّل navigator.geolocation للطلب الأصلي التقريبي، فزرار
   * «استخدم موقعي الحالي» اللي في الواجهة يشتغل من غير أي تغيير في الـHTML.
   */
  private static final String SHIM =
      "(function(){try{" +
      "if(!window.AndroidNotif||!AndroidNotif.requestLocation)return;" +
      "var G={getCurrentPosition:function(ok,err){window.__ebadGeoOk=ok;window.__ebadGeoErr=err;" +
      "var s=AndroidNotif.requestLocation();if(s==='denied'&&err)err({code:1,message:'denied'});}," +
      "watchPosition:function(){return 0;},clearWatch:function(){}};" +
      "try{Object.defineProperty(navigator,'geolocation',{value:G,configurable:true});}catch(e){navigator.geolocation=G;}" +
      "window.__ebadLoc=function(lat,lon,acc){var f=window.__ebadGeoOk;window.__ebadGeoOk=null;window.__ebadGeoErr=null;" +
      "if(f)f({coords:{latitude:lat,longitude:lon,accuracy:acc||0},timestamp:Date.now()});};" +
      "window.__ebadLocFail=function(r){var f=window.__ebadGeoErr;window.__ebadGeoOk=null;window.__ebadGeoErr=null;" +
      "if(f)f({code:2,message:r});};" +
      "}catch(e){}" +
      /* ألوان أشرطة النظام: بناخد اللون الظاهر فعليًا ورا شريط الحالة وشريط التنقل،
         والرئيسية بتاخد أخضر الهيرو عشان الشريط يدوب في الكارت. */
      "try{if(window.AndroidChrome&&AndroidChrome.setBars){" +
      "var ebBgAt=function(x,y){try{var el=document.elementFromPoint(x,y);" +
      "while(el){var c=getComputedStyle(el).backgroundColor;" +
      "if(c&&c!=='rgba(0, 0, 0, 0)'&&c!=='transparent')return c;el=el.parentElement;}}catch(e){}" +
      "return getComputedStyle(document.body).backgroundColor||'rgb(250,249,245)';};" +
      "var ebDark=function(c){var n=String(c).match(/\\d+/g)||[250,249,245];" +
      "var l=(0.299*(+n[0])+0.587*(+n[1])+0.114*(+n[2]))/255;return l<0.55;};" +
      "var ebBars=function(){try{" +
      "var h=location.hash||'';" +
      "var top=ebBgAt(Math.round(innerWidth/2),2);" +
      "var bot=ebBgAt(Math.round(innerWidth/2),Math.max(2,innerHeight-2));" +
      /* [1.38] الأخضر بقى بيبدأ تحت الكاميرا، فأعلى الرئيسية بقى كريمي زي أي شاشة،
         فبناخد اللون المقروء فعلًا: أيقونات غامقة على الفاتح وفاتحة على الغامق
         (المصحف/القصص/الأذان). */
      "AndroidChrome.setBars(top,bot,ebDark(top));" +
      "}catch(e){}};" +
      "window.addEventListener('hashchange',function(){setTimeout(ebBars,90);});" +
      "setTimeout(ebBars,250);setTimeout(ebBars,900);}}catch(e){}" +
      "})();";

  @Override
  public boolean onKeyDown(int code, KeyEvent e) {
    if (code == KeyEvent.KEYCODE_BACK && wv != null && wv.canGoBack()) {
      wv.goBack();
      return true;
    }
    return super.onKeyDown(code, e);
  }

  @Override
  protected void onActivityResult(int req, int res, android.content.Intent data) {
    super.onActivityResult(req, res, data);
    if (tts != null) tts.onActivityResult(req, res, data);
  }

  @Override
  protected void onDestroy() {
    try { if (piper != null) piper.destroy(); } catch (Throwable ignored) {}
    if (tts != null) { tts.destroy(); tts = null; }
    if (speech != null) { speech.destroy(); speech = null; }
    if (wv != null) { wv.destroy(); wv = null; }
    super.onDestroy();
  }
}
