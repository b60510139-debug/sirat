package com.ebad.alrahman;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import org.json.JSONObject;

import java.util.ArrayList;

/**
 * Speech-to-text for the تسميع screen. The WebView has no Web Speech API, so the
 * recognition runs natively and streams back into the page:
 *
 *   AndroidSpeech.isAvailable()          "yes" / "no"
 *   AndroidSpeech.permission()           "granted" / "ask"
 *   AndroidSpeech.startRecognition("ar-SA")
 *   AndroidSpeech.stopRecognition()
 *   AndroidSpeech.openSettings()         app permission settings screen
 *
 * The page receives:
 *   window.__tsNative.onResult(text, isFinal)
 *   window.__tsNative.onError(code, permanentDenial)
 *   window.__tsNative.onEnd()
 */
public class SpeechBridge {

    public static final int REQ_MIC = 4711;

    private final Activity act;
    private final WebView wv;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private SpeechRecognizer rec;
    private String lang = "ar-SA";
    private boolean asked = false;

    public SpeechBridge(Activity activity, WebView webView) {
        this.act = activity;
        this.wv = webView;
    }

    private void js(final String code) {
        ui.post(new Runnable() {
            @Override public void run() {
                try { wv.evaluateJavascript(code, null); } catch (Throwable ignored) {}
            }
        });
    }

    private void emit(String fn, String args) {
        js("window.__tsNative&&window.__tsNative." + fn + "(" + args + ")");
    }

    private boolean hasMic() {
        if (Build.VERSION.SDK_INT < 23) return true;
        return act.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    @JavascriptInterface
    public String isAvailable() {
        try { return SpeechRecognizer.isRecognitionAvailable(act) ? "yes" : "no"; }
        catch (Throwable t) { return "no"; }
    }

    @JavascriptInterface
    public String permission() {
        return hasMic() ? "granted" : "ask";
    }

    @JavascriptInterface
    public void startRecognition(final String language) {
        lang = (language == null || language.trim().length() == 0) ? "ar-SA" : language.trim();
        ui.post(new Runnable() {
            @Override public void run() {
                if (!SpeechRecognizer.isRecognitionAvailable(act)) {
                    emit("onError", "\"unavailable\",false");
                    emit("onEnd", "");
                    return;
                }
                if (!hasMic()) {
                    if (Build.VERSION.SDK_INT < 23) { begin(); return; }
                    asked = true;
                    act.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
                    return;
                }
                begin();
            }
        });
    }

    @JavascriptInterface
    public void stopRecognition() {
        ui.post(new Runnable() {
            @Override public void run() {
                try { if (rec != null) rec.stopListening(); } catch (Throwable ignored) {}
            }
        });
    }

    @JavascriptInterface
    public void openSettings() {
        ui.post(new Runnable() {
            @Override public void run() {
                try {
                    Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + act.getPackageName()));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    act.startActivity(i);
                } catch (Throwable ignored) {}
            }
        });
    }

    /** Forwarded from the activity. */
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode != REQ_MIC) return;
        boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (granted) { begin(); return; }
        boolean permanent = false;
        if (Build.VERSION.SDK_INT >= 23) {
            try { permanent = !act.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO); }
            catch (Throwable ignored) {}
        }
        emit("onError", "\"permission-denied\"," + permanent);
        emit("onEnd", "");
    }

    public void destroy() {
        ui.post(new Runnable() {
            @Override public void run() {
                try { if (rec != null) { rec.destroy(); rec = null; } } catch (Throwable ignored) {}
            }
        });
    }

    private void begin() {
        try {
            if (rec == null) {
                rec = SpeechRecognizer.createSpeechRecognizer(act);
                rec.setRecognitionListener(new L());
            }
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang);
            i.putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false);
            i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, act.getPackageName());
            rec.startListening(i);
            emit("onStart", "");
        } catch (Throwable t) {
            emit("onError", "\"client\",false");
            emit("onEnd", "");
        }
    }

    private static String first(Bundle b) {
        if (b == null) return null;
        ArrayList<String> xs = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (xs == null || xs.isEmpty()) return null;
        String s = xs.get(0);
        return (s == null || s.trim().length() == 0) ? null : s.trim();
    }

    private static String mapError(int e) {
        switch (e) {
            case SpeechRecognizer.ERROR_NO_MATCH:
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                return "no-speech";
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                return "network";
            case SpeechRecognizer.ERROR_AUDIO:
                return "audio";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                return "busy";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return "permission-denied";
            case SpeechRecognizer.ERROR_SERVER:
                return "server";
            default:
                return "client";
        }
    }

    private class L implements RecognitionListener {
        @Override public void onReadyForSpeech(Bundle params) {}
        @Override public void onBeginningOfSpeech() {}
        @Override public void onRmsChanged(float rmsdB) {}
        @Override public void onBufferReceived(byte[] buffer) {}
        @Override public void onEndOfSpeech() {}
        @Override public void onEvent(int eventType, Bundle params) {}

        @Override public void onError(int error) {
            String code = mapError(error);
            boolean perm = error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS;
            emit("onError", JSONObject.quote(code) + "," + perm);
            emit("onEnd", "");
        }

        @Override public void onResults(Bundle results) {
            String t = first(results);
            if (t != null) emit("onResult", JSONObject.quote(t) + ",true");
            emit("onEnd", "");
        }

        @Override public void onPartialResults(Bundle partialResults) {
            String t = first(partialResults);
            if (t != null) emit("onResult", JSONObject.quote(t) + ",false");
        }
    }
}
