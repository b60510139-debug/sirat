package com.ebad.alrahman;

import android.app.Activity;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;

/**
 * من أندرويد 15 وtargetSdk 35+ النظام بيمدد المحتوى تحت شريط الحالة وشريط التنقل غصب عن التطبيق.
 * الحل هنا إننا نمدد فعلًا ونحط حشوة بقدر أشرطة النظام على الـWebView نفسه، فالصفحة تفضل
 * متسطّبة بالظبط زي قبل الترقية: مفيش أي تغيير في CSS، وقياس --nav-h بيشوف نفس الارتفاع.
 *
 * أقل من أندرويد 11 (API 30) مفيش edge-to-edge أصلًا، فمفيش أي حاجة تتعمل.
 */
public final class Insets {

    private Insets() {}

    public static void apply(final Activity a, final View v) {
        apply(a, v, true);
    }

    /**
     * @param lightIcons true for the light screens (dark status-bar icons). The adhan screen is
     *                   dark, so it passes false and keeps the default light icons.
     */
    public static void apply(final Activity a, final View v, final boolean lightIcons) {
        apply(a, v, lightIcons, false);
    }

    /**
     * الويب فيو الرئيسية: تخطيط عادي — شريط الحالة وشريط التنقل ظاهرين دايمًا والمحتوى
     * بيبدأ تحتهم (مفيش ملء شاشة ومفيش أي حشوة من عندنا على الـView). ألوان الأشرطة
     * بتيجي من الصفحة نفسها عن طريق ChromeBridge.
     */
    public static void applyWeb(final Activity a, final View v, final boolean lightIcons) {
        v.setPadding(0, 0, 0, 0);
        try {
            if (Build.VERSION.SDK_INT >= 30) a.getWindow().setDecorFitsSystemWindows(true);
            /* [1.38] الرئيسية بقت فاتحة من فوق (الأخضر بيبدأ تحت الكاميرا)،
               فالشريط يبدأ كريمي بأيقونات غامقة بدل الأخضر. */
            a.getWindow().setStatusBarColor(Chrome.CREAM);
            a.getWindow().setNavigationBarColor(Chrome.CARD);
            if (Build.VERSION.SDK_INT >= 30) {
                WindowInsetsController c0 = a.getWindow().getInsetsController();
                int light0 = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                if (c0 != null) c0.setSystemBarsAppearance(light0, light0);
            }
        } catch (Throwable ignored) {}
        /* [1.34] من أندرويد 15 (targetSdk 35) النظام بيمدد المحتوى تحت شريط الحالة غصب عن
           decorFitsSystemWindows، فالخلفية الخضرا بقت توصل للحرف (مطلوب) بس العنوان كان
           بيقع تحت الكاميرا. هنا بنبعت ارتفاع الأشرطة للصفحة كمتغيرات CSS (--ebad-st/--ebad-sb)
           من غير أي حشوة على الـView، فالـCSS هو اللي بيزحزح المحتوى. */
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                v.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                    @Override public WindowInsets onApplyWindowInsets(View view, WindowInsets ins) {
                        android.graphics.Insets b = ins.getInsets(WindowInsets.Type.systemBars());
                        push(view, b.top, b.bottom, b.left, b.right);
                        return ins;
                    }
                });
                v.requestApplyInsets();
            }
        } catch (Throwable ignored) {}
    }

    private static void apply(final Activity a, final View v, final boolean lightIcons, final boolean webVars) {
        if (Build.VERSION.SDK_INT < 30) return;
        Window w = a.getWindow();
        w.setDecorFitsSystemWindows(false);
        v.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View view, WindowInsets ins) {
                /* أشرطة النظام بس — النوتش بيتعامل معاه CSS بـ env(safe-area-inset-top) */
                android.graphics.Insets b = ins.getInsets(WindowInsets.Type.systemBars());
                if (webVars) push(view, b.top, b.bottom, b.left, b.right);
                else view.setPadding(b.left, b.top, b.right, b.bottom);
                return ins;
            }
        });
        WindowInsetsController ctl = w.getInsetsController();
        if (ctl != null && lightIcons) {
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            ctl.setSystemBarsAppearance(light, light);
        }
        v.requestApplyInsets();
    }

    private static int lastTop, lastBottom, lastLeft, lastRight;

    /**
     * بيبعت الحواف الآمنة للصفحة كمتغيرات CSS: --ebad-st / --ebad-sb / --ebad-sl / --ebad-sr.
     * الويب بياخد max() بينها وبين env(safe-area-inset-*) فمفيش ازدواج.
     */
    public static void push(View v, int top, int bottom, int left, int right) {
        lastTop = top; lastBottom = bottom; lastLeft = left; lastRight = right;
        if (!(v instanceof android.webkit.WebView)) return;
        /* [1.36] WindowInsets بترجّع بيكسلات فيزيائية، والـpx في CSS جوّه الويب فيو = dp.
           من غير التحويل ده شريط ٢٤dp بيتبعت ٦٦–٧٢px على جهاز 3x، فالفراغ بيبقى تلاتة أضعاف. */
        float d = 1f;
        try { d = v.getResources().getDisplayMetrics().density; } catch (Throwable ignored) {}
        if (d <= 0f) d = 1f;
        int topDp = Math.round(top / d), bottomDp = Math.round(bottom / d);
        int leftDp = Math.round(left / d), rightDp = Math.round(right / d);
        String js = "(function(){var r=document.documentElement;if(!r)return;"
                + "r.style.setProperty('--ebad-st','" + topDp + "px');"
                + "r.style.setProperty('--ebad-sb','" + bottomDp + "px');"
                + "r.style.setProperty('--ebad-sl','" + leftDp + "px');"
                + "r.style.setProperty('--ebad-sr','" + rightDp + "px');})();";
        try { ((android.webkit.WebView) v).evaluateJavascript(js, null); } catch (Throwable ignored) {}
    }

    /** بعد كل تحميل صفحة: نعيد إرسال آخر قيم معروفة (المتغيرات بتضيع مع الـreload). */
    public static void reapply(View v) {
        push(v, lastTop, lastBottom, lastLeft, lastRight);
    }
}
