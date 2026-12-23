package com.ebad.alrahman;

import android.app.Activity;
import android.content.ContentValues;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * فيديو اليوم — تنزيل الملف اليومي جوه التطبيق (خاص بالتطبيق، شغال أوفلاين)
 * وتصدير نسخة للمعرض لما اليوزر يدوس «نزّل على تليفوني».
 *
 *   AndroidDaily.state()                  → {hd,sd,wm,free}
 *   AndroidDaily.playUrl(kind)            → file:///... أو ""
 *   AndroidDaily.fetchJson()              → __dvJson(ok, text)
 *   AndroidDaily.download(kind, url, exp) → __dvDl(kind,pct) ثم __dvDlDone(kind,ok,err)
 *   AndroidDaily.export(kind, name)       → __dvExport(ok, uri)
 *   AndroidDaily.clear(kind)
 *
 * العلامة المائية مش بتتحرق هنا: النسخة العامة بتنزّل ملف العلامة الجاهز (kind = wm)
 * من نفس الـfeed، والنسخة الخاصة بتنزّل الملف النضيف بس.
 */
public class Daily {

  private static final String TAG = "EBAD";
  private static final String FEED = "https://ebad-alrahman.surge.sh/daily.json";
  private static final String FOLDER = "EbadAlRahman";

  private final Activity act;
  private final WebView wv;
  private volatile boolean busy = false;

  public Daily(Activity a, WebView w) { act = a; wv = w; }

  /* ---------- أدوات ---------- */

  private File dir() {
    File d = new File(act.getFilesDir(), "daily");
    try { if (!d.exists()) d.mkdirs(); } catch (Throwable t) {}
    return d;
  }

  private static String safe(String s) {
    if (s == null) return "";
    return s.replaceAll("[^a-zA-Z0-9]", "");
  }

  private File file(String kind) { return new File(dir(), "cur_" + safe(kind) + ".mp4"); }

  private static String q(String s) {
    if (s == null) return "\"\"";
    StringBuilder b = new StringBuilder("\"");
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c == '"' || c == '\\') b.append('\\').append(c);
      else if (c == '\n') b.append("\\n");
      else if (c == '\r') b.append("\\r");
      else if (c == '\t') b.append("\\t");
      else if (c < 32) b.append(' ');
      else b.append(c);
    }
    return b.append('"').toString();
  }

  private void js(final String code) {
    try {
      act.runOnUiThread(new Runnable() {
        @Override public void run() {
          try { wv.evaluateJavascript(code, null); } catch (Throwable t) {}
        }
      });
    } catch (Throwable t) {}
  }

  private static String readAll(InputStream in) throws Exception {
    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
    byte[] buf = new byte[16 * 1024];
    int r;
    while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
    in.close();
    return new String(bo.toByteArray(), "UTF-8");
  }

  /* ---------- الحالة ---------- */

  @JavascriptInterface
  public String state() {
    StringBuilder b = new StringBuilder("{");
    try {
      long hd = file("hd").exists() ? file("hd").length() : 0;
      long sd = file("sd").exists() ? file("sd").length() : 0;
      long wm = file("wm").exists() ? file("wm").length() : 0;
      b.append("\"hd\":").append(hd).append(",\"sd\":").append(sd).append(",\"wm\":").append(wm);
      b.append(",\"free\":").append(act.getFilesDir().getUsableSpace());
    } catch (Throwable t) {
      b.append("\"hd\":0,\"sd\":0,\"wm\":0,\"free\":0");
    }
    return b.append("}").toString();
  }

  @JavascriptInterface
  public String playUrl(String kind) {
    try {
      File f = file(kind);
      if (!f.exists() || f.length() < 2048) return "";
      return "file://" + f.getAbsolutePath();
    } catch (Throwable t) { return ""; }
  }

  @JavascriptInterface
  public void clear(String kind) {
    try { File f = file(kind); if (f.exists()) f.delete(); } catch (Throwable t) {}
  }

  /* ---------- الـfeed ---------- */

  @JavascriptInterface
  public void fetchJson() {
    new Thread(new Runnable() {
      @Override public void run() {
        String body = null;
        HttpURLConnection c = null;
        try {
          c = (HttpURLConnection) new URL(FEED).openConnection();
          c.setConnectTimeout(12000);
          c.setReadTimeout(18000);
          c.setInstanceFollowRedirects(true);
          c.setRequestProperty("Cache-Control", "no-cache");
          c.setRequestProperty("Accept", "application/json");
          int code = c.getResponseCode();
          if (code == 200) body = readAll(c.getInputStream());
        } catch (Throwable t) {
          Log.w(TAG, "daily feed: " + t);
        } finally {
          try { if (c != null) c.disconnect(); } catch (Throwable t) {}
        }
        js("window.__dvJson&&window.__dvJson(" + (body != null) + "," + q(body == null ? "" : body) + ")");
      }
    }).start();
  }

  /* ---------- التنزيل ---------- */

  @JavascriptInterface
  public void download(final String kind, final String url, final long expect) {
    final String k = safe(kind);
    if (k.length() == 0 || url == null || url.length() < 8) {
      js("window.__dvDlDone&&window.__dvDlDone(" + q(kind) + ",false," + q("bad-args") + ")");
      return;
    }
    if (busy) {
      js("window.__dvDlDone&&window.__dvDlDone(" + q(k) + ",false," + q("busy") + ")");
      return;
    }
    busy = true;
    new Thread(new Runnable() {
      @Override public void run() {
        File tmp = new File(dir(), "cur_" + k + ".part");
        File dst = file(k);
        String err = "";
        boolean ok = false;
        HttpURLConnection c = null;
        InputStream in = null;
        FileOutputStream out = null;
        try {
          try { if (tmp.exists()) tmp.delete(); } catch (Throwable t) {}
          c = (HttpURLConnection) new URL(url).openConnection();
          c.setConnectTimeout(15000);
          c.setReadTimeout(30000);
          c.setInstanceFollowRedirects(true);
          c.setRequestProperty("Accept", "*/*");
          c.setRequestProperty("User-Agent", "EbadAlRahman/1.62 Android");
          int code = c.getResponseCode();
          if (code != 200 && code != 206) { err = "http-" + code; }
          else {
            long total = c.getContentLength() > 0 ? c.getContentLength() : expect;
            in = c.getInputStream();
            out = new FileOutputStream(tmp);
            byte[] buf = new byte[64 * 1024];
            long got = 0;
            int lastPct = -1;
            int r;
            while ((r = in.read(buf)) > 0) {
              out.write(buf, 0, r);
              got += r;
              if (total > 0) {
                int pct = (int) (got * 100 / total);
                if (pct >= lastPct + 4) { lastPct = pct; js("window.__dvDl&&window.__dvDl(" + q(k) + "," + pct + ")"); }
              }
            }
            out.flush();
            out.close();
            out = null;
            in.close();
            in = null;
            long size = tmp.length();
            if (size < 2048) err = "too-small";
            else if (expect > 0 && size < expect * 6 / 10) err = "short";
            else {
              try { if (dst.exists()) dst.delete(); } catch (Throwable t) {}
              if (!tmp.renameTo(dst)) err = "rename";
              else { ok = true; js("window.__dvDl&&window.__dvDl(" + q(k) + ",100)"); }
            }
          }
        } catch (Throwable t) {
          err = String.valueOf(t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
        } finally {
          try { if (out != null) out.close(); } catch (Throwable t) {}
          try { if (in != null) in.close(); } catch (Throwable t) {}
          try { if (c != null) c.disconnect(); } catch (Throwable t) {}
          try { if (!ok && tmp.exists()) tmp.delete(); } catch (Throwable t) {}
          busy = false;
        }
        js("window.__dvDlDone&&window.__dvDlDone(" + q(k) + "," + ok + "," + q(err) + ")");
      }
    }).start();
  }

  /* ---------- التصدير للمعرض ---------- */

  @JavascriptInterface
  public void export(final String kind, final String name) {
    new Thread(new Runnable() {
      @Override public void run() {
        String uri = "";
        try {
          File f = file(kind);
          if (f.exists() && f.length() > 2048) uri = publish(f, name);
        } catch (Throwable t) {
          Log.w(TAG, "daily export: " + t);
        }
        js("window.__dvExport&&window.__dvExport(" + (uri.length() > 0) + "," + q(uri) + ")");
      }
    }).start();
  }

  private String publish(File f, String name) {
    String nm = (name == null || name.trim().length() == 0) ? f.getName() : name.trim();
    if (!nm.toLowerCase().endsWith(".mp4")) nm = nm + ".mp4";
    if (Build.VERSION.SDK_INT >= 29) return publishModern(f, nm);
    return publishLegacy(f, nm);
  }

  private String publishModern(File f, String nm) {
    try {
      ContentValues v = new ContentValues();
      v.put(MediaStore.MediaColumns.DISPLAY_NAME, nm);
      v.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
      v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/" + FOLDER);
      Uri uri = act.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
      if (uri == null) return "";
      OutputStream out = act.getContentResolver().openOutputStream(uri);
      if (out == null) return "";
      FileInputStream in = new FileInputStream(f);
      byte[] buf = new byte[64 * 1024];
      int r;
      while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
      in.close();
      out.flush();
      out.close();
      return uri.toString();
    } catch (Throwable t) {
      Log.w(TAG, "daily publish: " + t);
      return "";
    }
  }

  private String publishLegacy(File f, String nm) {
    try {
      if (Build.VERSION.SDK_INT < 29
          && act.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
             != android.content.pm.PackageManager.PERMISSION_GRANTED) return "";
      File base = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES);
      File d = new File(base, FOLDER);
      if (!d.exists() && !d.mkdirs()) return "";
      File dest = new File(d, nm);
      FileInputStream in = new FileInputStream(f);
      FileOutputStream out = new FileOutputStream(dest);
      byte[] buf = new byte[64 * 1024];
      int r;
      while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
      in.close();
      out.flush();
      out.close();
      MediaScannerConnection.scanFile(act, new String[]{dest.getAbsolutePath()},
          new String[]{"video/mp4"}, null);
      return Uri.fromFile(dest).toString();
    } catch (Throwable t) {
      return "";
    }
  }
}
