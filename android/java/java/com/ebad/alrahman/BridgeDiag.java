package com.ebad.alrahman;

import android.app.Activity;
import android.os.Build;
import android.webkit.JavascriptInterface;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * [1.52] تشخيص الجسور: بيسجّل نتيجة تسجيل كل جسر (نجح / فشل + سبب الفشل)
 * ويعرضها لشاشة الإعدادات → تشخيص الجسور، عشان المستخدم يشوف المشكلة من غير Logcat.
 */
public class BridgeDiag {

  private static final Map<String, String> M = new LinkedHashMap<String, String>();
  private static final Map<String, String> D = new LinkedHashMap<String, String>();

  private final Activity act;

  public BridgeDiag(Activity a) { this.act = a; }

  /** تفصيل إضافي يظهر تحت اسم الجسر */
  public static void detail(String name, String text) {
    if (text == null) return;
    if (text.length() > 400) text = text.substring(0, 400);
    synchronized (D) { D.put(name, text); }
  }

  public static void ok(String name) {
    synchronized (M) { M.put(name, "ok"); }
  }

  public static void fail(String name, Throwable t) {
    String msg;
    if (t == null) {
      msg = "error";
    } else {
      String m = t.getMessage();
      msg = t.getClass().getSimpleName() + (m == null || m.length() == 0 ? "" : ": " + m);
    }
    if (msg.length() > 300) msg = msg.substring(0, 300);
    synchronized (M) { M.put(name, msg); }
  }

  @JavascriptInterface
  public String report() {
    String vn = "";
    long vc = 0;
    try {
      android.content.pm.PackageInfo pi =
          act.getPackageManager().getPackageInfo(act.getPackageName(), 0);
      vn = pi.versionName == null ? "" : pi.versionName;
      vc = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
    } catch (Throwable ignored) {}

    StringBuilder sb = new StringBuilder();
    sb.append("{\"versionName\":\"").append(esc(vn)).append("\",\"versionCode\":").append(vc)
      .append(",\"release\":\"").append(esc(Build.VERSION.RELEASE)).append("\"")
      .append(",\"sdk\":").append(Build.VERSION.SDK_INT)
      .append(",\"model\":\"").append(esc(Build.MANUFACTURER + " " + Build.MODEL)).append("\"")
      .append(",\"bridges\":{");
    boolean first = true;
    synchronized (M) {
      for (Map.Entry<String, String> e : M.entrySet()) {
        if (!first) sb.append(',');
        first = false;
        sb.append('"').append(esc(e.getKey())).append("\":\"").append(esc(e.getValue())).append('"');
      }
    }
    sb.append("},\"details\":{");
    first = true;
    synchronized (D) {
      for (Map.Entry<String, String> e : D.entrySet()) {
        if (!first) sb.append(',');
        first = false;
        sb.append('"').append(esc(e.getKey())).append("\":\"").append(esc(e.getValue())).append('"');
      }
    }
    sb.append("}}");
    return sb.toString();
  }

  private static String esc(String s) {
    if (s == null) return "";
    return s.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", " ").replace("\r", " ").replace("\t", " ");
  }
}
