package com.ebad.alrahman.notif;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.util.Base64;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * شاشة الأذان اللي بتفتح لوحدها وقت الصلاة (full-screen intent).
 *
 * بتعرض اسم الصلاة والقارئ والوقت وزرار إيقاف، بنفس لغة التطبيق (adhan.html).
 * بتقفل نفسها لما الأذان يخلص أو لما يدوس إيقاف، ومبتسيبش أي حاجة شغالة بعدها:
 * الـWebView بيتدمر في onDestroy، ومفيش مؤقّت بيعدّي عمر الشاشة.
 */
public class AdhanActivity extends Activity {

    public static final String EXTRA_PRAYER = "prayer";
    public static final String EXTRA_VOICE = "voice";
    public static final String EXTRA_TIME = "time";
    /** [1.61] الشاشة اتفتحت من إشعار بديل (مفيش خدمة شغالة) فما تقفلش نفسها لوحدها. */
    public static final String EXTRA_FALLBACK = "fallback";

    private WebView wv;
    private boolean fallback;
    private final Handler poll = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!AdhanService.isRunning()) { finish(); return; }
            poll.postDelayed(this, 700);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        String prayer = getIntent().getStringExtra(EXTRA_PRAYER);
        String voice = getIntent().getStringExtra(EXTRA_VOICE);
        String time = getIntent().getStringExtra(EXTRA_TIME);
        fallback = getIntent().getBooleanExtra(EXTRA_FALLBACK, false);

        wv = new WebView(this);
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        wv.setBackgroundColor(0xFF0A110D);
        wv.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        wv.addJavascriptInterface(new ScreenBridge(this), "AndroidAdhanScreen");
        wv.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) {
                return serveFont(req == null ? null : req.getUrl().toString());
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, String url) {
                return serveFont(url);
            }
        });
        wv.loadUrl("file:///android_asset/adhan.html?p=" + enc(prayer) + "&v=" + enc(voice) + "&t=" + enc(time));
        setContentView(wv);
        com.ebad.alrahman.Insets.apply(this, wv, false);
        /* شاشة الأذان غامقة: أشرطة بلونها وأيقونات فاتحة. */
        com.ebad.alrahman.Chrome.apply(this, "#0e2a1e", "#0e2a1e", true);
    }

    /**
     * الخطوط بتتخدم من الرام: الطلب على https://ebad.invalid/__f/<name> بيتقاطع
     * هنا، البايتات بتتفك من الـassets المشفّرة وترجع للـWebView كخط جاهز، ومفيش
     * ملف خط على القرص في أي لحظة.
     */
    private WebResourceResponse serveFont(String url) {
        if (url == null || url.indexOf("/__f/") < 0) return null;
        String name = url.substring(url.lastIndexOf('/') + 1);
        int q = name.indexOf('?');
        if (q >= 0) name = name.substring(0, q);
        byte[] data = FontVault.get(this, name);
        Map<String, String> h = new HashMap<String, String>();
        h.put("Access-Control-Allow-Origin", "*");
        h.put("Cache-Control", "no-store");
        if (data == null) {
            return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
        }
        WebResourceResponse r = new WebResourceResponse("font/woff2", null, new ByteArrayInputStream(data));
        r.setResponseHeaders(h);
        return r;
    }

    private static String enc(String s) {
        try { return s == null ? "" : java.net.URLEncoder.encode(s, "UTF-8"); }
        catch (Throwable t) { return ""; }
    }

    @Override
    protected void onStart() {
        super.onStart();
        poll.removeCallbacks(tick);
        /* في مسار الإشعار البديل مفيش خدمة بتشغّل صوت، فالشاشة تفضل لحد ما المستخدم يقفلها. */
        if (!fallback) poll.postDelayed(tick, 700);
    }

    @Override
    protected void onStop() {
        poll.removeCallbacks(tick);
        super.onStop();
        /* الشاشة مش ظاهرة = مفيش داعي تفضل موجودة */
        if (!isChangingConfigurations()) finish();
    }

    @Override
    protected void onDestroy() {
        poll.removeCallbacks(tick);
        if (wv != null) { try { wv.destroy(); } catch (Throwable t) {} wv = null; }
        super.onDestroy();
    }

    /** جسر بسيط: زرار الإيقاف بيوقف الأذان ويقفل الشاشة. */
    static class ScreenBridge {
        private final AdhanActivity act;
        ScreenBridge(AdhanActivity a) { act = a; }

        /** خط احتياطي: لو التقاطع لأي سبب ماشتغلش، الصفحة بتاخد البايتات base64. */
        @android.webkit.JavascriptInterface
        public String font(String name) {
            byte[] b = FontVault.get(act, name);
            return b == null ? "" : Base64.encodeToString(b, Base64.NO_WRAP);
        }

        @android.webkit.JavascriptInterface
        public void stop() {
            try { AdhanService.stop(act); } catch (Throwable t) {}
            act.runOnUiThread(new Runnable() { @Override public void run() { act.finish(); } });
        }
    }
}
