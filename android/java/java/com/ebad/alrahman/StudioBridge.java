package com.ebad.alrahman;

import android.Manifest;
import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * جسر «الاستوديو»: الويب بيبعت الملف على أجزاء (base64) والجافا بتحفظه في معرض
 * الصور/الفيديوهات (MediaStore) وممكن تفتح شيت المشاركة.
 *
 *   AndroidStudio.begin(name, mime)  → توكن
 *   AndroidStudio.chunk(tok, b64)    → true
 *   AndroidStudio.finish(tok)        → content:// أو "" (وبيحفظ في المعرض)
 *   AndroidStudio.share(uri, mime)
 *   AndroidStudio.needPerm()         → true لو أندرويد قديم ومحتاج إذن تخزين
 *   AndroidStudio.askPerm()          → بيطلب الإذن
 */
public class StudioBridge {

    private static final String FOLDER = "EbadAlRahman";

    private final Activity act;
    private final Map<String, File> files = new HashMap<>();
    private final Map<String, OutputStream> outs = new HashMap<>();
    private int n = 0;
    private String lastUri = "";

    public StudioBridge(Activity a) { this.act = a; }

    /** أندرويد ١٠+ بيسمح بالكتابة في المعرض من غير أي إذن. */
    /* [1.50] قائمة ملفات مجلد جوه assets — عشان المكتبات تقرا أي ملف جديد
     * من غير ما نثبّت الأسماء أو العدد في الكود.
     * بيرجّع JSON: ["c01.webp","c02.webp",...] أو [] لو المجلد مش موجود. */
    @JavascriptInterface
    public String listAssets(String dir) {
        StringBuilder sb = new StringBuilder("[");
        try {
            String d = dir == null ? "" : dir.replaceAll("^/+|/+$", "");
            String[] fs = act.getAssets().list(d);
            if (fs != null) {
                java.util.Arrays.sort(fs);
                boolean first = true;
                for (String f : fs) {
                    String lf = f.toLowerCase();
                    if (!(lf.endsWith(".webp") || lf.endsWith(".jpg") || lf.endsWith(".jpeg")
                            || lf.endsWith(".png") || lf.endsWith(".mp4") || lf.endsWith(".webm"))) continue;
                    if (!first) sb.append(',');
                    first = false;
                    sb.append('"').append(f).append('"');
                }
            }
        } catch (Throwable t) { return "[]"; }
        sb.append(']');
        return sb.toString();
    }

    @JavascriptInterface
    public boolean ok() { return Build.VERSION.SDK_INT >= 29; }

    /** أندرويد ٩ وأقدم محتاج إذن الكتابة على التخزين. */
    @JavascriptInterface
    public boolean needPerm() {
        if (Build.VERSION.SDK_INT >= 29) return false;
        try {
            return act.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    @JavascriptInterface
    public void askPerm() {
        if (Build.VERSION.SDK_INT >= 29) return;
        act.runOnUiThread(new Runnable() {
            @Override public void run() {
                try {
                    act.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 4711);
                } catch (Throwable t) {}
            }
        });
    }

    @JavascriptInterface
    public String begin(String name, String mime) {
        try {
            File dir = new File(act.getCacheDir(), "studio");
            if (!dir.exists() && !dir.mkdirs()) return "";
            String safe = name == null ? "ebad.mp4" : name.replaceAll("[^A-Za-z0-9._-]", "_");
            File f = new File(dir, safe);
            OutputStream o = new FileOutputStream(f);
            String tok = "t" + (++n);
            files.put(tok, f);
            outs.put(tok, o);
            return tok;
        } catch (Throwable t) {
            return "";
        }
    }

    @JavascriptInterface
    public boolean chunk(String tok, String b64) {
        OutputStream o = outs.get(tok);
        if (o == null || b64 == null) return false;
        try {
            o.write(Base64.decode(b64, Base64.DEFAULT));
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    @JavascriptInterface
    public String finish(String tok) {
        OutputStream o = outs.remove(tok);
        File f = files.remove(tok);
        if (o == null || f == null) return "";
        try { o.flush(); o.close(); } catch (Throwable t) {}
        String uri = publish(f);
        try { f.delete(); } catch (Throwable t) {}
        return uri;
    }

    private String publish(File f) {
        String nm = f.getName().toLowerCase();
        boolean img = nm.endsWith(".png");
        String mime = img ? "image/png" : (nm.endsWith(".webm") ? "video/webm" : "video/mp4");
        if (Build.VERSION.SDK_INT >= 29) return publishModern(f, img, mime);
        return publishLegacy(f, img, mime);
    }

    /** أندرويد ١٠+: MediaStore مباشرة من غير أذونات. */
    private String publishModern(File f, boolean img, String mime) {
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, f.getName());
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            v.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    (img ? Environment.DIRECTORY_PICTURES : Environment.DIRECTORY_MOVIES) + "/" + FOLDER);
            Uri target = img ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                             : MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
            Uri uri = act.getContentResolver().insert(target, v);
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
            lastUri = uri.toString();
            return lastUri;
        } catch (Throwable t) {
            return "";
        }
    }

    /** أندرويد ٩ وأقدم: كتابة في مجلد المعرض + MediaScanner عشان يظهر في الجاليري. */
    private String publishLegacy(File f, boolean img, String mime) {
        try {
            if (needPerm()) return "";
            File base = Environment.getExternalStoragePublicDirectory(
                    img ? Environment.DIRECTORY_PICTURES : Environment.DIRECTORY_MOVIES);
            File dir = new File(base, FOLDER);
            if (!dir.exists() && !dir.mkdirs()) return "";
            File dest = new File(dir, f.getName());
            FileInputStream in = new FileInputStream(f);
            FileOutputStream out = new FileOutputStream(dest);
            byte[] buf = new byte[64 * 1024];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            in.close();
            out.flush();
            out.close();
            final String path = dest.getAbsolutePath();
            MediaScannerConnection.scanFile(act, new String[]{path}, new String[]{mime},
                    new MediaScannerConnection.OnScanCompletedListener() {
                        @Override public void onScanCompleted(String p, Uri u) {
                            if (u != null) lastUri = u.toString();
                        }
                    });
            lastUri = Uri.fromFile(dest).toString();
            return lastUri;
        } catch (Throwable t) {
            return "";
        }
    }

    @JavascriptInterface
    public void share(final String uriStr, final String mime) {
        final String u = (uriStr == null || uriStr.length() == 0) ? lastUri : uriStr;
        if (u == null || u.length() == 0) return;
        act.runOnUiThread(new Runnable() {
            @Override public void run() {
                try {
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType(mime == null || mime.length() == 0 ? "video/mp4" : mime);
                    i.putExtra(Intent.EXTRA_STREAM, Uri.parse(u));
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    act.startActivity(Intent.createChooser(i, "مشاركة"));
                } catch (Throwable t) {}
            }
        });
    }
}
