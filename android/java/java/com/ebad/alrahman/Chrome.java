package com.ebad.alrahman;

import android.app.Activity;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsetsController;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** تطبيق ألوان أشرطة النظام اللي بتيجي من الويب. */
public final class Chrome {

    public static final int GREEN = 0xFF14603F;
    public static final int CREAM = 0xFFFAF9F5;
    public static final int CARD = 0xFFFFFFFF;

    private Chrome() {}

    /** يقبل "#14603f" أو "rgb(20,96,63)" أو "rgba(...)". */
    public static int color(String s, int fallback) {
        try {
            if (s == null) return fallback;
            s = s.trim();
            if (s.startsWith("#")) {
                String h = s.substring(1);
                if (h.length() == 6) return 0xFF000000 | Integer.parseInt(h, 16);
                if (h.length() == 3) {
                    StringBuilder b = new StringBuilder();
                    for (int i = 0; i < 3; i++) { char c = h.charAt(i); b.append(c).append(c); }
                    return 0xFF000000 | Integer.parseInt(b.toString(), 16);
                }
            }
            if (s.startsWith("rgb")) {
                Matcher m = Pattern.compile("(\\d+)(?:\\.\\d+)?").matcher(s);
                int[] v = new int[3];
                int i = 0;
                while (m.find() && i < 3) v[i++] = Integer.parseInt(m.group(1));
                if (i == 3) return 0xFF000000 | (v[0] << 16) | (v[1] << 8) | v[2];
            }
        } catch (Throwable ignored) {}
        return fallback;
    }

    public static void apply(Activity a, String statusColor, String navColor, boolean lightIcons) {
        try {
            Window w = a.getWindow();
            w.setStatusBarColor(color(statusColor, GREEN));
            w.setNavigationBarColor(color(navColor, CREAM));
            if (Build.VERSION.SDK_INT >= 29) {
                w.setStatusBarContrastEnforced(false);
                w.setNavigationBarContrastEnforced(false);
            }
            int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if (Build.VERSION.SDK_INT >= 30) {
                WindowInsetsController c = w.getInsetsController();
                if (c != null) c.setSystemBarsAppearance(lightIcons ? 0 : mask, mask);
            } else if (Build.VERSION.SDK_INT >= 23) {
                View d = w.getDecorView();
                int f = d.getSystemUiVisibility();
                if (lightIcons) f &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                else f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                d.setSystemUiVisibility(f);
            }
        } catch (Throwable ignored) {}
    }
}
