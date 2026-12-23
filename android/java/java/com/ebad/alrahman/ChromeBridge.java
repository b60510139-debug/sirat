package com.ebad.alrahman;

import android.app.Activity;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsetsController;
import android.webkit.JavascriptInterface;

/**
 * ألوان أشرطة النظام من الويب: كل شاشة بتبعت لونها، فالشريط بيدوب في الصفحة
 * ومفيش خط فاصل ولا فراغ بلون ثابت.
 *
 * setBars(statusColor, navColor, lightIcons)
 *   lightIcons = true  → أيقونات فاتحة (أبيض) على خلفية غامقة
 *   lightIcons = false → أيقونات غامقة على خلفية فاتحة
 */
public class ChromeBridge {

    private final Activity activity;

    public ChromeBridge(Activity activity) { this.activity = activity; }

    /** [1.36] رقم نسخة التطبيق الحقيقي — الشاشة كانت بتعرض «١.١» مكتوبة بالإيد. */
    @JavascriptInterface
    public String version() {
        try {
            return activity.getPackageManager()
                    .getPackageInfo(activity.getPackageName(), 0).versionName;
        } catch (Throwable t) { return ""; }
    }

    @JavascriptInterface
    public void setBars(final String statusColor, final String navColor, final boolean lightIcons) {
        activity.runOnUiThread(new Runnable() {
            @Override public void run() { Chrome.apply(activity, statusColor, navColor, lightIcons); }
        });
    }
}
