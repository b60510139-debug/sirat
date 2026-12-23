package com.ebad.alrahman;

import android.app.Activity;
import android.content.pm.PackageInfo;
import android.content.res.AssetManager;
import android.util.Log;
import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * محمّل الويب الذاتي — بيحدّث صفحة التطبيق (assets) من غير APK جديد.
 *
 *   https://ebad-alrahman.surge.sh/web/version.json
 *   { "version": 166, "sha256": "...", "url": ".../web/index-166.html",
 *     "min_apk": 72, "files": [ {"path":"assets/data/qasas-add.js","sha256":"...","url":"..."} ] }
 *
 * الفكرة: أول تشغيل بننسخ شجرة assets لمساحة التطبيق، وبعد كده بنحمّل من هناك.
 * نفس نوع المسار (file://) عشان localStorage مايتغيّرش. النسخة الجديدة تتنزّل في
 * الخلفية وتتطبّق في الفتحة اللي بعدها. أي فشل = نرجع للنسخة القديمة ثم للمدمجة.
 */
public class WebUpdate {

  private static final String TAG = "EBAD";
  /* المسار بيتحدد لكل نسخة من المانيفست: web.base (خاصة/عامة) */
  private String base = "https://ebad-alrahman.surge.sh/web/";
  private String host = "ebad-alrahman.surge.sh";

  private void readBase() {
    try {
      android.content.pm.ApplicationInfo ai = act.getPackageManager()
          .getApplicationInfo(act.getPackageName(), android.content.pm.PackageManager.GET_META_DATA);
      if (ai != null && ai.metaData != null) {
        String b = ai.metaData.getString("web.base");
        if (b != null && b.startsWith("https://") && b.endsWith("/")) {
          base = b;
          host = b.substring(8);
          int slash = host.indexOf('/');
          if (slash > 0) host = host.substring(0, slash);
        }
      }
    } catch (Throwable t) {}
  }

  private final Activity act;
  private volatile boolean busy = false;

  public WebUpdate(Activity a) { act = a; readBase(); }

  /* ---------- المسارات ---------- */

  private File root() {
    File d = new File(act.getFilesDir(), "web");
    try { if (!d.exists()) d.mkdirs(); } catch (Throwable t) {}
    return d;
  }
  private File live() { return new File(root(), "index.html"); }
  private File prev() { return new File(root(), "prev.html"); }
  private File next() { return new File(root(), "next.html"); }
  private File state() { return new File(root(), "state.json"); }
  private File stage() { return new File(root(), "stage"); }

  private int appCode() {
    try {
      PackageInfo pi = act.getPackageManager().getPackageInfo(act.getPackageName(), 0);
      return pi.versionCode;
    } catch (Throwable t) { return 0; }
  }

  private JSONObject readState() {
    try {
      InputStream in = new FileInputStream(state());
      java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
      byte[] b = new byte[4096]; int n;
      while ((n = in.read(b)) > 0) bo.write(b, 0, n);
      in.close();
      return new JSONObject(new String(bo.toByteArray(), "UTF-8"));
    } catch (Throwable t) { return new JSONObject(); }
  }
  private void writeState(JSONObject o) {
    try {
      OutputStream out = new FileOutputStream(state());
      out.write(o.toString().getBytes("UTF-8"));
      out.flush(); out.close();
    } catch (Throwable t) {}
  }

  /** المسار اللي الويب لازم يتحمّل منه دلوقتي، أو null = النسخة المدمجة. */
  public String livePath() {
    try {
      File f = live();
      if (f.exists() && f.length() > 1024) return "file://" + f.getAbsolutePath();
    } catch (Throwable t) {}
    return null;
  }

  /* ---------- أول تشغيل: انسخ assets ---------- */

  public void ensureBundle() {
    if (live().exists() && live().length() > 1024) return;
    try {
      copyTree("", root());
      File idx = new File(root(), "index.html");
      if (idx.exists()) {
        /* النسخة المدمجة هي نقطة البداية */
        copy(idx, live());
      }
      JSONObject st = readState();
      st.put("version", 0);
      st.put("bootOk", true);
      writeState(st);
    } catch (Throwable t) {
      Log.w(TAG, "web bundle: " + t);
    }
  }

  private void copyTree(String path, File out) throws Exception {
    AssetManager am = act.getAssets();
    String[] names = am.list(path);
    if (names == null || names.length == 0) {
      copyAsset(path, new File(out, new File(path).getName()));
      return;
    }
    for (String n : names) {
      String child = path.length() == 0 ? n : path + "/" + n;
      String[] sub = am.list(child);
      if (sub != null && sub.length > 0) {
        File d = new File(out, n);
        if (!d.exists()) d.mkdirs();
        copyTree(child, d);
      } else {
        copyAsset(child, new File(out, n));
      }
    }
  }

  private void copyAsset(String asset, File dst) {
    InputStream in = null; OutputStream o = null;
    try {
      in = act.getAssets().open(asset);
      o = new FileOutputStream(dst);
      byte[] b = new byte[64 * 1024]; int n;
      while ((n = in.read(b)) > 0) o.write(b, 0, n);
      o.flush();
    } catch (Throwable t) {
      Log.w(TAG, "copy " + asset + ": " + t);
    } finally {
      try { if (o != null) o.close(); } catch (Throwable t) {}
      try { if (in != null) in.close(); } catch (Throwable t) {}
    }
  }

  private static void copy(File a, File b) throws Exception {
    InputStream in = new FileInputStream(a);
    OutputStream o = new FileOutputStream(b);
    byte[] buf = new byte[64 * 1024]; int n;
    while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
    o.flush(); o.close(); in.close();
  }

  /* ---------- الإقلاع ---------- */

  /** بتتنادى أول ما التطبيق يفتح: لو فيه نسخة معلّقة ومش متأكد إنها شغالة، ارجع. */
  public void onBoot() {
    try {
      JSONObject st = readState();
      if (st.optBoolean("pendingApply", false)) {
        if (!st.optBoolean("pendingBootOk", false) && prev().exists()) {
          copy(prev(), live());
          st.put("pendingApply", false);
          st.put("version", st.optInt("prevVersion", 0));
          writeState(st);
          Log.w(TAG, "web update reverted");
        }
      }
    } catch (Throwable t) {}
  }

  /** الصفحة بتقول «أنا قمت» — النسخة دي تثبت. */
  @JavascriptInterface
  public void ok(int version) {
    try {
      JSONObject st = readState();
      if (st.optInt("version", 0) == version) {
        st.put("pendingBootOk", true);
        st.put("pendingApply", false);
        writeState(st);
      }
    } catch (Throwable t) {}
  }

  /** زرار «رجّع النسخة المدمجة». */
  @JavascriptInterface
  public void reset() {
    try {
      deleteTree(root());
      JSONObject st = new JSONObject();
      st.put("version", 0);
      st.put("bootOk", true);
      root().mkdirs();
      writeState(st);
    } catch (Throwable t) {}
  }

  private static void deleteTree(File f) {
    try {
      File[] kids = f.listFiles();
      if (kids != null) for (File k : kids) deleteTree(k);
      f.delete();
    } catch (Throwable t) {}
  }

  @JavascriptInterface
  public int version() { return readState().optInt("version", 0); }

  /* ---------- الفحص والتنزيل ---------- */

  public void check() {
    if (busy) return;
    busy = true;
    new Thread(new Runnable() {
      @Override public void run() {
        try { doCheck(); } catch (Throwable t) { Log.w(TAG, "web check: " + t); }
        busy = false;
      }
    }).start();
  }

  private void doCheck() throws Exception {
    JSONObject st = readState();
    int have = st.optInt("version", 0);
    JSONObject v = new JSONObject(get(base + "version.json"));
    int ver = v.optInt("version", 0);
    int minApk = v.optInt("min_apk", 0);
    if (ver <= have) return;
    if (minApk > 0 && appCode() < minApk) return;
    String url = v.optString("url", "");
    String sha = v.optString("sha256", "");
    if (!url.startsWith("https://" + host + "/") || sha.length() != 64) return;

    File tmp = new File(root(), "next.tmp");
    if (!download(url, tmp)) return;
    if (!sha256(tmp).equalsIgnoreCase(sha)) { tmp.delete(); Log.w(TAG, "web sha mismatch"); return; }

    /* الملفات الإضافية */
    JSONArray files = v.optJSONArray("files");
    File stg = stage();
    deleteTree(stg); stg.mkdirs();
    if (files != null) {
      for (int i = 0; i < files.length(); i++) {
        JSONObject f = files.getJSONObject(i);
        String p = f.optString("path", "");
        String fu = f.optString("url", "");
        String fs = f.optString("sha256", "");
        if (p.length() == 0 || !fu.startsWith("https://" + host + "/") || fs.length() != 64) continue;
        if (p.contains("..")) continue;
        File dst = new File(stg, p);
        File parent = dst.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        if (download(fu, dst) && sha256(dst).equalsIgnoreCase(fs)) {
          File real = new File(root(), p);
          File rp = real.getParentFile();
          if (rp != null && !rp.exists()) rp.mkdirs();
          try { copy(dst, real); } catch (Throwable t) {}
        }
      }
      deleteTree(stg);
    }

    /* جهّز التطبيق في الفتحة الجاية */
    if (live().exists()) copy(live(), prev());
    if (!tmp.renameTo(next())) { copy(tmp, next()); tmp.delete(); }
    st.put("prevVersion", have);
    st.put("pendingVersion", ver);
    st.put("pendingApply", true);
    st.put("pendingBootOk", false);
    writeState(st);
    Log.w(TAG, "web update staged: " + ver);
  }

  /** بيتنادى من onBoot بعد ما نتأكد: لو فيه next.html → يبقى هو النسخة الجديدة. */
  public void applyPending() {
    try {
      if (!next().exists() || next().length() < 1024) return;
      JSONObject st = readState();
      copy(next(), live());
      next().delete();
      st.put("version", st.optInt("pendingVersion", 0));
      st.put("pendingApply", true);
      st.put("pendingBootOk", false);
      writeState(st);
    } catch (Throwable t) {}
  }

  /* ---------- أدوات ---------- */

  private String get(String u) throws Exception {
    HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
    c.setConnectTimeout(12000); c.setReadTimeout(20000);
    c.setInstanceFollowRedirects(true);
    c.setRequestProperty("Cache-Control", "no-cache");
    int code = c.getResponseCode();
    if (code != 200) { c.disconnect(); return "{}"; }
    InputStream in = c.getInputStream();
    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
    byte[] b = new byte[8192]; int n;
    while ((n = in.read(b)) > 0) bo.write(b, 0, n);
    in.close(); c.disconnect();
    return new String(bo.toByteArray(), "UTF-8");
  }

  private boolean download(String u, File dst) {
    HttpURLConnection c = null; InputStream in = null; OutputStream o = null;
    try {
      c = (HttpURLConnection) new URL(u).openConnection();
      c.setConnectTimeout(15000); c.setReadTimeout(40000);
      c.setInstanceFollowRedirects(true);
      if (c.getResponseCode() != 200) return false;
      in = c.getInputStream();
      o = new FileOutputStream(dst);
      byte[] b = new byte[64 * 1024]; int n;
      while ((n = in.read(b)) > 0) o.write(b, 0, n);
      o.flush();
      return dst.length() > 1024;
    } catch (Throwable t) {
      Log.w(TAG, "web dl: " + t);
      return false;
    } finally {
      try { if (o != null) o.close(); } catch (Throwable t) {}
      try { if (in != null) in.close(); } catch (Throwable t) {}
      try { if (c != null) c.disconnect(); } catch (Throwable t) {}
    }
  }

  private static String sha256(File f) {
    try {
      MessageDigest md = MessageDigest.getInstance("SHA-256");
      InputStream in = new FileInputStream(f);
      byte[] b = new byte[64 * 1024]; int n;
      while ((n = in.read(b)) > 0) md.update(b, 0, n);
      in.close();
      StringBuilder sb = new StringBuilder();
      for (byte x : md.digest()) sb.append(String.format("%02x", x));
      return sb.toString();
    } catch (Throwable t) { return ""; }
  }
}
