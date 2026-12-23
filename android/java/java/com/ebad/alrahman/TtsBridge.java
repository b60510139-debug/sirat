package com.ebad.alrahman;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import java.util.Locale;
import java.util.Set;

/**
 * Text-to-speech for the اسمع buttons. A WebView has no speechSynthesis at all,
 * so the page cannot talk on its own; this bridge speaks through the platform
 * engine and picks an Arabic voice explicitly.
 *
 *   AndroidTTS.status()        "ready" / "nodata" / "noengine" / "init"
 *   AndroidTTS.voiceName()     the Arabic voice that will be used
 *   AndroidTTS.speak(text)     speaks it now (flushes anything playing)
 *   AndroidTTS.stop()
 *   AndroidTTS.installVoice()  opens the system TTS install / voice-data screen
 *   AndroidTTS.refresh()       re-checks after the user comes back
 *
 * The page receives window.__ttsNative.onDone(id) / .onError(id) / .onState(state)
 */
public class TtsBridge {

  public static final int REQ_CHECK_TTS = 4713;

  private static final int ST_INIT = 0, ST_READY = 1, ST_NODATA = 2, ST_NOENGINE = 3;

  private final Activity act;
  private final WebView wv;
  private final Handler ui = new Handler(Looper.getMainLooper());

  private TextToSpeech tts;
  private int state = ST_INIT;
  private String voiceLabel = "";
  private long uttSeq = 0;
  /* [1.35] الصوت اللي المستخدم اختاره من شاشة الإعدادات (اسم الصوت كما يرجّعه المحرّك) */
  private String chosenVoice = null;
  private boolean pendingSpeak = false;
  private String pendingText = null;

  public TtsBridge(Activity activity, WebView webView) {
    this.act = activity;
    this.wv = webView;
    init();
  }

  private void js(final String code) {
    ui.post(new Runnable() {
      @Override public void run() {
        try { wv.evaluateJavascript(code, null); } catch (Throwable ignored) {}
      }
    });
  }

  private static String quote(String s) {
    if (s == null) return "null";
    return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
  }

  private String stateName() {
    switch (state) {
      case ST_READY: return "ready";
      case ST_NODATA: return "nodata";
      case ST_NOENGINE: return "noengine";
      default: return "init";
    }
  }

  private void emitState() {
    js("window.__ttsNative&&window.__ttsNative.onState(" + quote(stateName()) + ")");
    if (state == ST_READY && pendingSpeak && pendingText != null) {
      pendingSpeak = false;
      final String t = pendingText;
      pendingText = null;
      speak(t);
    }
  }

  private void init() {
    ui.post(new Runnable() {
      @Override public void run() {
        try {
          if (tts != null) { try { tts.shutdown(); } catch (Throwable ignored) {} tts = null; }
          state = ST_INIT;
          tts = new TextToSpeech(act.getApplicationContext(), new TextToSpeech.OnInitListener() {
            @Override public void onInit(int status) {
              if (status != TextToSpeech.SUCCESS) { state = ST_NOENGINE; emitState(); return; }
              pickArabic();
            }
          });
          try {
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
              @Override public void onStart(String id) {}
              /* API 26+: نطاق الحروف اللي بيتكلم دلوقتي — بيدرّب الترجمة النصية */
              @Override public void onRangeStart(String id, int start, int end, int frame) {
                js("window.__ttsNative&&window.__ttsNative.onRange(" + start + "," + end + ")");
              }
              @Override public void onDone(String id) {
                js("window.__ttsNative&&window.__ttsNative.onDone(" + quote(id) + ")");
              }
              @Override public void onError(String id) {
                js("window.__ttsNative&&window.__ttsNative.onError(" + quote(id) + ")");
              }
            });
          } catch (Throwable ignored) {}
        } catch (Throwable t) {
          state = ST_NOENGINE;
          emitState();
        }
      }
    });
  }

  /* نبرة أعمق شوية: بتتطبّق دايمًا لما ما نلاقيش دليل إن الصوت راجل،
     عشان القراءة ما تطلعش بصوت ست. */
  private void applyTone(boolean alreadyMale) {
    try {
      if (alreadyMale) { tts.setPitch(0.95f); tts.setSpeechRate(0.98f); }
      else { tts.setPitch(0.62f); tts.setSpeechRate(0.92f); }
    } catch (Throwable ignored) {}
  }

  /* صوت راجل: أندرويد ما فيهوش خاصية «النوع» رسميًا، فبندوّر على أي دليل في
     اسم الصوت أو خصائصه (male/female)، ولو مفيش دليل بنختار الصوت ونوطّي
     النبرة شوية عشان ما يبقاش صوت ست. */
  private static boolean hasToken(String s, String[] toks) {
    if (s == null) return false;
    String l = s.toLowerCase(Locale.US);
    for (int i = 0; i < toks.length; i++) if (l.contains(toks[i])) return true;
    return false;
  }
  private static final String[] MALE_TOK = {
      "male", "man", "masculin", "m0", "m1", "m2", "m3", "m4", "m5", "رجل", "ذكر"};
  private static final String[] FEMALE_TOK = {
      "female", "woman", "feminin", "f0", "f1", "f2", "f3", "f4", "f5", "امرأة", "أنثى"};

  private static int genderRank(Voice v) {
    String name = "";
    try { name = v.getName(); } catch (Throwable ignored) {}
    StringBuilder feat = new StringBuilder();
    try {
      Set<String> fs = v.getFeatures();
      if (fs != null) for (String f : fs) feat.append(f).append(' ');
    } catch (Throwable ignored) {}
    String all = name + " " + feat.toString();
    if (hasToken(all, FEMALE_TOK)) return 2;      /* دليل إنه ست */
    if (hasToken(all, MALE_TOK)) return 0;        /* دليل إنه راجل */
    return 1;                                     /* مش معروف */
  }

  /** ar-EG first, then ar-SA, then any Arabic voice — وراجل قبل ست. */
  private void pickArabic() {
    try {
      /* [1.35] لو المستخدم اختار صوت من الإعدادات، هو الأولوية قبل أي كشف تلقائي */
      if (chosenVoice != null) {
        try {
          Set<Voice> cv = tts.getVoices();
          if (cv != null) {
            for (Voice v : cv) {
              if (chosenVoice.equals(v.getName())) {
                if (tts.setVoice(v) == TextToSpeech.SUCCESS) {
                  state = ST_READY;
                  applyTone(genderRank(v) == 0);
                  voiceLabel = v.getLocale().getDisplayName() + " — " + v.getName();
                  emitState();
                  return;
                }
              }
            }
          }
        } catch (Throwable ignored) {}
      }
      Voice best = null;
      int bestRank = 9999;
      boolean bestMale = false;
      Set<Voice> voices = null;
      try { voices = tts.getVoices(); } catch (Throwable ignored) {}
      if (voices != null) {
        for (Voice v : voices) {
          Locale l = v.getLocale();
          if (l == null || !"ar".equalsIgnoreCase(l.getLanguage())) continue;
          if (v.isNetworkConnectionRequired()) continue;
          String c = l.getCountry() == null ? "" : l.getCountry().toUpperCase(Locale.US);
          int loc;
          if ("EG".equals(c)) loc = 0;
          else if ("SA".equals(c)) loc = 1;
          else if (c.length() == 0) loc = 2;
          else loc = 3;
          int g = genderRank(v);
          int rank = g * 10 + loc;   /* النوع الأول، وبعده البلد */
          if (rank < bestRank) { bestRank = rank; best = v; bestMale = (g == 0); }
        }
      }
      if (best != null) {
        int r = tts.setVoice(best);
        if (r == TextToSpeech.SUCCESS) {
          state = ST_READY;
          applyTone(bestMale);
          voiceLabel = best.getLocale().getDisplayName() + " — " + best.getName() + (bestMale ? " · راجل" : " · نبرة أعمق");
          emitState();
          return;
        }
      }
      int res = tts.setLanguage(new Locale("ar", "EG"));
      if (res == TextToSpeech.LANG_MISSING_DATA) { state = ST_NODATA; emitState(); return; }
      if (res == TextToSpeech.LANG_NOT_SUPPORTED) {
        res = tts.setLanguage(new Locale("ar", "SA"));
        if (res == TextToSpeech.LANG_MISSING_DATA) { state = ST_NODATA; emitState(); return; }
        if (res == TextToSpeech.LANG_NOT_SUPPORTED) {
          res = tts.setLanguage(new Locale("ar"));
          if (res == TextToSpeech.LANG_MISSING_DATA) { state = ST_NODATA; emitState(); return; }
          if (res == TextToSpeech.LANG_NOT_SUPPORTED) { state = ST_NOENGINE; emitState(); return; }
        }
      }
      state = ST_READY;
      applyTone(false);
      voiceLabel = (tts.getLanguage() != null ? tts.getLanguage().getDisplayName() : "ar") + " · نبرة أعمق";
      emitState();
    } catch (Throwable t) {
      state = ST_NOENGINE;
      emitState();
    }
  }

  /** [1.35] كل الأصوات اللي المحرّك بيرجّعها، كـJSON، عشان شاشة الاختيار والتشخيص. */
  @JavascriptInterface
  public String voices() {
    StringBuilder sb = new StringBuilder("[");
    try {
      Set<Voice> vs = tts != null ? tts.getVoices() : null;
      if (vs != null) {
        boolean first = true;
        for (Voice v : vs) {
          Locale l = null;
          String nm = "";
          try { l = v.getLocale(); nm = v.getName(); } catch (Throwable ignored) {}
          if (l == null) continue;
          int g = genderRank(v);
          boolean net = false;
          try { net = v.isNetworkConnectionRequired(); } catch (Throwable ignored) {}
          if (!first) sb.append(',');
          first = false;
          sb.append("{\"n\":").append(quote(nm))
            .append(",\"lang\":").append(quote(l.getLanguage()))
            .append(",\"loc\":").append(quote(l.toString()))
            .append(",\"disp\":").append(quote(l.getDisplayName()))
            .append(",\"net\":").append(net)
            .append(",\"g\":").append(g == 0 ? "\"male\"" : (g == 2 ? "\"female\"" : "\"unknown\""))
            .append('}');
        }
      }
    } catch (Throwable ignored) {}
    return sb.append(']').toString();
  }

  /** اسم محرّك الكلام اللي على الجهاز — للتشخيص. */
  @JavascriptInterface
  public String engine() {
    try { if (tts != null) return String.valueOf(tts.getDefaultEngine()); } catch (Throwable ignored) {}
    return "";
  }

  /** الصوت المختار حاليًا (فاضي = تلقائي). */
  @JavascriptInterface
  public String chosen() { return chosenVoice == null ? "" : chosenVoice; }

  /** [1.35] تثبيت صوت بالاسم. بيرجّع true لو المحرّك قبل الصوت. */
  @JavascriptInterface
  public boolean setVoice(String name) {
    try {
      if (tts == null || name == null || name.length() == 0) return false;
      Set<Voice> vs = tts.getVoices();
      if (vs == null) return false;
      for (Voice v : vs) {
        if (name.equals(v.getName())) {
          if (tts.setVoice(v) == TextToSpeech.SUCCESS) {
            chosenVoice = name;
            applyTone(genderRank(v) == 0);
            voiceLabel = v.getLocale().getDisplayName() + " — " + v.getName();
            state = ST_READY;
            emitState();
            return true;
          }
        }
      }
    } catch (Throwable ignored) {}
    return false;
  }

  @JavascriptInterface
  public String status() { return stateName(); }

  @JavascriptInterface
  public String voiceName() { return voiceLabel; }

  @JavascriptInterface
  public void refresh() { init(); }

  @JavascriptInterface
  public void speak(final String text) {
    if (text == null || text.trim().length() == 0) return;
    ui.post(new Runnable() {
      @Override public void run() {
        if (state != ST_READY) {
          pendingSpeak = true;
          pendingText = text;
          init();
          return;
        }
        try {
          uttSeq++;
          Bundle p = new Bundle();
          p.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f);
          tts.speak(text, TextToSpeech.QUEUE_FLUSH, p, "u" + uttSeq);
        } catch (Throwable t) {
          js("window.__ttsNative&&window.__ttsNative.onError(\"engine\")");
        }
      }
    });
  }

  @JavascriptInterface
  public void stop() {
    ui.post(new Runnable() {
      @Override public void run() {
        try { if (tts != null) tts.stop(); } catch (Throwable ignored) {}
      }
    });
  }

  /** System voice-data check, then the install screen when data is missing. */
  @JavascriptInterface
  public void installVoice() {
    ui.post(new Runnable() {
      @Override public void run() {
        try {
          Intent check = new Intent(TextToSpeech.Engine.ACTION_CHECK_TTS_DATA);
          act.startActivityForResult(check, REQ_CHECK_TTS);
        } catch (Throwable t) {
          openTtsSettings();
        }
      }
    });
  }

  @JavascriptInterface
  public void openSettings() {
    ui.post(new Runnable() {
      @Override public void run() { openTtsSettings(); }
    });
  }

  private void openTtsSettings() {
    try {
      Intent i = new Intent("com.android.settings.TTS_SETTINGS");
      i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      act.startActivity(i);
    } catch (Throwable t) {
      try {
        Intent i = new Intent(android.provider.Settings.ACTION_SETTINGS);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        act.startActivity(i);
      } catch (Throwable ignored) {}
    }
  }

  private void showInstallDialog() {
    try {
      new AlertDialog.Builder(act)
          .setTitle("مفيش صوت عربي على الجهاز")
          .setMessage("التطبيق بيقرأ بصوت النظام، وتلفونك مفيهوش صوت عربي متسطّب. "
              + "دوس «تثبيت الصوت» ونزّل بيانات الصوت العربي، وبعدها ارجع وجرّب تاني.")
          .setPositiveButton("تثبيت الصوت", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) { installVoice(); }
          })
          .setNegativeButton("بعدين", null)
          .show();
    } catch (Throwable ignored) {}
  }

  /** Forwarded from the activity. */
  public void onActivityResult(int requestCode, int resultCode, Intent data) {
    if (requestCode != REQ_CHECK_TTS) return;
    if (resultCode == TextToSpeech.Engine.CHECK_VOICE_DATA_PASS) {
      init();
      return;
    }
    try {
      Intent install = new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA);
      install.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      act.startActivity(install);
    } catch (Throwable t) {
      openTtsSettings();
    }
  }

  public void destroy() {
    ui.post(new Runnable() {
      @Override public void run() {
        try { if (tts != null) { tts.stop(); tts.shutdown(); tts = null; } } catch (Throwable ignored) {}
      }
    });
  }
}
