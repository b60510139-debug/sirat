package com.ebad.alrahman;

import android.app.Activity;
import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * [1.37 تجربة] صوت piper العربي (vits-piper ar_JO-kareem-medium، مكمّم) جوّه التطبيق،
 * أوفلاين بالكامل. الموديل وبيانات espeak-ng بيتفكّوا من assets مرة واحدة لأول تشغيل.
 *
 *   AndroidPiper.status()        "idle" / "preparing" / "ready" / "error"
 *   AndroidPiper.prepare()       فكّ الملفات وتحميل الموديل (مرة واحدة)
 *   AndroidPiper.speak(text)     يقرا النص بالموديل
 *   AndroidPiper.stop()
 *   AndroidPiper.info()          JSON: {state, err, sampleRate, modelBytes}
 *
 * الصفحة بتستقبل window.__piperNative.onState(state, err)
 */
public class PiperTts {

  private static final String ASSET_DIR = "piper";
  private static final String MODEL = "model.onnx";
  private static final String TOKENS = "tokens.txt";
  private static final String DATA = "espeak-ng-data";

  private final Activity act;
  private final WebView wv;
  private final Handler ui = new Handler(Looper.getMainLooper());

  private volatile String state = "idle";
  private volatile String err = "";
  private volatile OfflineTts tts = null;
  private volatile AudioTrack track = null;
  private volatile Thread worker = null;
  private volatile boolean stopFlag = false;

  public PiperTts(Activity activity, WebView webView) {
    this.act = activity;
    this.wv = webView;
    try {
      com.ebad.alrahman.BridgeDiag.detail("AndroidPiper",
          "state=" + state + " root=" + (activity == null ? "?" : root().getAbsolutePath()));
    } catch (Throwable ignored) {}
  }

  private void note(String step, Throwable t) {
    String m = (t == null ? "" : (t.getClass().getSimpleName() + ": " + t.getMessage()));
    try { com.ebad.alrahman.BridgeDiag.detail("AndroidPiper", step + " → " + m); } catch (Throwable ignored) {}
  }

  private void js(final String code) {
    ui.post(new Runnable() {
      @Override public void run() {
        try { wv.evaluateJavascript(code, null); } catch (Throwable ignored) {}
      }
    });
  }

  private void setState(String st, String msg) {
    state = st;
    err = msg == null ? "" : msg;
    js("window.__piperNative&&window.__piperNative.onState(" + q(state) + "," + q(err) + ")");
  }

  private static String q(String s) {
    if (s == null) return "null";
    return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ") + "\"";
  }

  private File root() { return new File(act.getFilesDir(), ASSET_DIR); }

  private static boolean looksReady(File root) {
    File m = new File(root, MODEL);
    File t = new File(root, TOKENS);
    File d = new File(root, DATA);
    return m.isFile() && m.length() > 1000000 && t.isFile() && d.isDirectory();
  }

  /* نسخ شجرة assets/piper إلى filesDir/piper (مرة واحدة بس) */
  private void extract() throws IOException {
    File root = root();
    if (!root.exists() && !root.mkdirs()) throw new IOException("mkdir-failed");
    AssetManager am = act.getAssets();
    copyTree(am, ASSET_DIR, root);
  }

  private void copyTree(AssetManager am, String assetPath, File outDir) throws IOException {
    String[] kids = am.list(assetPath);
    if (kids == null || kids.length == 0) {
      copyFile(am, assetPath, outDir);
      return;
    }
    if (!outDir.exists() && !outDir.mkdirs()) throw new IOException("mkdir-failed:" + outDir);
    for (String k : kids) {
      String childAsset = assetPath + "/" + k;
      File childOut = new File(outDir, k);
      String[] grand = am.list(childAsset);
      if (grand != null && grand.length > 0) {
        copyTree(am, childAsset, childOut);
      } else {
        copyFile(am, childAsset, childOut);
      }
    }
  }

  private void copyFile(AssetManager am, String assetPath, File out) throws IOException {
    long assetLen = -1;
    try {
      AssetFileDescriptor fd = am.openFd(assetPath);
      assetLen = fd.getLength();
      fd.close();
    } catch (Throwable ignored) { }
    if (out.isFile() && out.length() > 0 && (assetLen < 0 || out.length() == assetLen)) return;

    File tmp = new File(out.getParentFile(), out.getName() + ".tmp");
    InputStream in = null;
    OutputStream os = null;
    long written = 0;
    try {
      in = am.open(assetPath);
      os = new FileOutputStream(tmp);
      byte[] buf = new byte[64 * 1024];
      int k;
      while ((k = in.read(buf)) > 0) { os.write(buf, 0, k); written += k; }
      os.flush();
    } catch (IOException e) {
      throw new IOException("copy:" + assetPath + ":" + e.getMessage());
    } finally {
      try { if (os != null) os.close(); } catch (Throwable ignored) {}
      try { if (in != null) in.close(); } catch (Throwable ignored) {}
    }
    if (written <= 0) throw new IOException("empty:" + assetPath);
    if (assetLen >= 0 && written != assetLen) {
      tmp.delete();
      throw new IOException("short:" + assetPath + ":" + written + "/" + assetLen);
    }
    if (out.exists() && !out.delete()) throw new IOException("delete-old:" + out.getName());
    if (!tmp.renameTo(out)) throw new IOException("rename:" + out.getName());
  }

  private synchronized void load() {
    if (tts != null) { setState("ready", ""); return; }
    try {
      if (!looksReady(root())) {
        setState("preparing", "");
        try { extract(); }
        catch (Throwable t) { note("extract", t); throw t; }
        if (!looksReady(root())) {
          File m = new File(root(), MODEL);
          note("verify-after-extract", new IOException("model=" + m.length() + "B tokens=" +
              new File(root(), TOKENS).length() + "B dataDir=" + new File(root(), DATA).isDirectory()));
        }
      }
      File root = root();
      try { com.ebad.alrahman.BridgeDiag.detail("AndroidPiper", "loading " + new File(root, MODEL).getAbsolutePath()
          + " (" + new File(root, MODEL).length() + "B)"); } catch (Throwable ignored) {}
      OfflineTtsVitsModelConfig vits = OfflineTtsVitsModelConfig.builder()
          .setModel(new File(root, MODEL).getAbsolutePath())
          .setTokens(new File(root, TOKENS).getAbsolutePath())
          .setDataDir(new File(root, DATA).getAbsolutePath())
          .setNoiseScale(0.667f)
          .setNoiseScaleW(0.8f)
          .setLengthScale(1.0f)
          .build();
      OfflineTtsModelConfig mc = OfflineTtsModelConfig.builder()
          .setVits(vits)
          .setNumThreads(2)
          .setDebug(false)
          .setProvider("cpu")
          .build();
      OfflineTtsConfig cfg = OfflineTtsConfig.builder()
          .setModel(mc)
          .setMaxNumSentences(1)
          .build();
      tts = new OfflineTts(cfg);
      setState("ready", "");
    } catch (Throwable t) {
      tts = null;
      note("sherpa-init", t);
      setState("error", String.valueOf(t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage()));
    }
  }

  private void stopTrack() {
    AudioTrack t = track;
    track = null;
    if (t != null) {
      try { t.pause(); } catch (Throwable ignored) {}
      try { t.flush(); } catch (Throwable ignored) {}
      try { t.release(); } catch (Throwable ignored) {}
    }
  }

  @JavascriptInterface
  public String status() { return state; }

  @JavascriptInterface
  public String info() {
    File m = new File(root(), MODEL);
    int sr = 0;
    try { if (tts != null) sr = tts.getSampleRate(); } catch (Throwable ignored) {}
    return "{\"state\":" + q(state) + ",\"err\":" + q(err) + ",\"sampleRate\":" + sr
        + ",\"modelBytes\":" + m.length() + "}";
  }

  @JavascriptInterface
  public void prepare() {
    if ("ready".equals(state) || "preparing".equals(state)) { setState(state, err); return; }
    new Thread(new Runnable() {
      @Override public void run() { load(); }
    }).start();
  }

  @JavascriptInterface
  public void speak(final String text) {
    if (text == null || text.trim().length() == 0) return;
    stopFlag = false;
    stopTrack();
    worker = new Thread(new Runnable() {
      @Override public void run() {
        try {
          if (tts == null) load();
          if (tts == null || !"ready".equals(state)) { js("window.__piperNative&&window.__piperNative.onError(" + q(err) + ")"); return; }
          long t0 = System.currentTimeMillis();
          GeneratedAudio audio = tts.generate(text);
          long genMs = System.currentTimeMillis() - t0;
          if (stopFlag || audio == null) return;
          float[] samples = audio.getSamples();
          int sr = audio.getSampleRate();
          if (samples == null || samples.length == 0) {
            js("window.__piperNative&&window.__piperNative.onError('empty')");
            return;
          }
          js("window.__piperNative&&window.__piperNative.onGen(" + genMs + "," + (samples.length * 1000L / Math.max(1, sr)) + ")");
          AudioTrack t = new AudioTrack.Builder()
              .setAudioAttributes(new AudioAttributes.Builder()
                  .setUsage(AudioAttributes.USAGE_MEDIA)
                  .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                  .build())
              .setAudioFormat(new AudioFormat.Builder()
                  .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                  .setSampleRate(sr)
                  .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                  .build())
              .setBufferSizeInBytes(Math.max(4096, samples.length * 4))
              .setTransferMode(AudioTrack.MODE_STATIC)
              .build();
          track = t;
          t.write(samples, 0, samples.length, AudioTrack.WRITE_BLOCKING);
          if (stopFlag) { stopTrack(); return; }
          t.play();
          long durMs = samples.length * 1000L / Math.max(1, sr);
          Thread.sleep(Math.max(50, durMs));
          stopTrack();
          js("window.__piperNative&&window.__piperNative.onDone()");
        } catch (Throwable t) {
          js("window.__piperNative&&window.__piperNative.onError(" + q(String.valueOf(t.getMessage())) + ")");
        }
      }
    });
    worker.start();
  }


  /* ---------- [1.50] توليد WAV لتصدير الفيديو بصوت ----------
   * wav(text, reqId): بيولّد الصوت في ثريد منفصل ويرجّع WAV (PCM 16-bit mono) base64
   * عبر window.__piperNative.onWav(reqId, sampleRate, base64) أو onWavError(reqId, err).
   * مش بنبلوكش ثريد الـJS عشان التوليد بياخد ثواني. */
  @JavascriptInterface
  public void wav(final String text, final String reqId) {
    final String rid = reqId == null ? "" : reqId;
    if (text == null || text.trim().length() == 0) {
      js("window.__piperNative&&window.__piperNative.onWavError(" + q(rid) + ",'empty')");
      return;
    }
    new Thread(new Runnable() {
      @Override public void run() {
        try {
          if (tts == null) load();
          if (tts == null || !"ready".equals(state)) {
            js("window.__piperNative&&window.__piperNative.onWavError(" + q(rid) + "," + q(err) + ")");
            return;
          }
          GeneratedAudio audio = tts.generate(text);
          if (audio == null) {
            js("window.__piperNative&&window.__piperNative.onWavError(" + q(rid) + ",'null')");
            return;
          }
          float[] samples = audio.getSamples();
          int sr = audio.getSampleRate();
          if (samples == null || samples.length == 0) {
            js("window.__piperNative&&window.__piperNative.onWavError(" + q(rid) + ",'empty')");
            return;
          }
          byte[] wav = pcmToWav(samples, sr, 1);
          String b64 = Base64.encodeToString(wav, Base64.NO_WRAP);
          js("window.__piperNative&&window.__piperNative.onWav(" + q(rid) + "," + sr + "," + q(b64) + ")");
        } catch (Throwable t) {
          js("window.__piperNative&&window.__piperNative.onWavError(" + q(rid) + "," + q(String.valueOf(t.getMessage())) + ")");
        }
      }
    }).start();
  }

  /* float samples (-1..1) -> WAV PCM 16-bit */
  private static byte[] pcmToWav(float[] s, int sr, int ch) {
    int dataLen = s.length * 2;
    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream(44 + dataLen);
    try {
      java.io.DataOutputStream d = new java.io.DataOutputStream(bo);
      d.writeBytes("RIFF");
      d.writeInt(Integer.reverseBytes(36 + dataLen));
      d.writeBytes("WAVE");
      d.writeBytes("fmt ");
      d.writeInt(Integer.reverseBytes(16));
      d.writeShort(Short.reverseBytes((short) 1));
      d.writeShort(Short.reverseBytes((short) ch));
      d.writeInt(Integer.reverseBytes(sr));
      d.writeInt(Integer.reverseBytes(sr * ch * 2));
      d.writeShort(Short.reverseBytes((short) (ch * 2)));
      d.writeShort(Short.reverseBytes((short) 16));
      d.writeBytes("data");
      d.writeInt(Integer.reverseBytes(dataLen));
      for (int i = 0; i < s.length; i++) {
        float v = s[i];
        if (v > 1f) v = 1f; else if (v < -1f) v = -1f;
        int iv = (int) Math.round(v * 32767f);
        d.writeShort(Short.reverseBytes((short) iv));
      }
      d.flush();
    } catch (IOException e) { /* مش هيحصل مع ByteArrayOutputStream */ }
    return bo.toByteArray();
  }

  @JavascriptInterface
  public void stop() {
    stopFlag = true;
    stopTrack();
    js("window.__piperNative&&window.__piperNative.onDone()");
  }

  public void destroy() {
    stopTrack();
    try { if (tts != null) { tts.release(); tts = null; } } catch (Throwable ignored) {}
  }
}
