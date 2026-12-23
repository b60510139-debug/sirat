package com.ebad.alrahman;

import android.app.Activity;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * [1.43] الشات الذكي: نداء Gemini REST من داخل التطبيق نفسه (مش من الـWebView)
 * عشان مفيش CORS ولا referrer، والمفتاح بيفضل على الجهاز — مفيش أي سيرفر بتاعنا.
 *
 * ask(key, model, fallbackModel, bodyJson, cbId)
 *   بيتنفّذ في ثريد منفصل، وبعد ما يخلص بينده window.__aiDone(cbId, ok, text)
 *   text = نص الرد لو ok، أو "HTTP_CODE|message" لو فشل.
 */
public class ChatApi {

    private static final String BASE = "https://generativelanguage.googleapis.com/v1beta/models/";
    private final Activity act;
    private final WebView web;

    public ChatApi(Activity a, WebView w) { this.act = a; this.web = w; }

    @JavascriptInterface
    public void ask(final String key, final String model, final String fallbackModel,
                    final String body, final String cbId) {
        final String k = key == null ? "" : key.trim();
        if (k.length() == 0) { done(cbId, false, "nokey|لا يوجد مفتاح"); return; }
        final String m1 = (model == null || model.length() == 0) ? "gemini-3.8-flash" : model.trim();
        final String m2 = fallbackModel == null ? "" : fallbackModel.trim();
        new Thread(new Runnable() {
            @Override public void run() {
                String[] r = post(k, m1, body);
                if (r[0] == null && m2.length() > 0 && "404".equals(r[2])) {
                    r = post(k, m2, body);
                }
                if (r[0] != null) done(cbId, true, r[0]);
                else done(cbId, false, r[2] + "|" + r[1]);
            }
        }).start();
    }

    /** @return {text|null, errMessage, httpCode} */
    private String[] post(String key, String model, String body) {
        HttpURLConnection c = null;
        try {
            URL u = new URL(BASE + model + ":generateContent");
            c = (HttpURLConnection) u.openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(20000);
            c.setReadTimeout(90000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setRequestProperty("x-goog-api-key", key);
            byte[] out = (body == null ? "{}" : body).getBytes("UTF-8");
            c.setFixedLengthStreamingMode(out.length);
            OutputStream os = c.getOutputStream();
            os.write(out);
            os.flush();
            os.close();

            int code = c.getResponseCode();
            InputStream in = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
            String resp = read(in);
            if (code < 200 || code >= 300) {
                String msg = "";
                try { msg = new JSONObject(resp).getJSONObject("error").optString("message", ""); }
                catch (Throwable ignored) { msg = trim(resp); }
                return new String[]{null, msg, String.valueOf(code)};
            }
            String text = extract(resp);
            if (text == null || text.length() == 0) {
                return new String[]{null, "رد فاضي من الموديل", "200"};
            }
            return new String[]{text, "", "200"};
        } catch (Throwable t) {
            return new String[]{null, String.valueOf(t.getMessage()), "0"};
        } finally {
            try { if (c != null) c.disconnect(); } catch (Throwable ignored) {}
        }
    }

    /** بيلمّ كل أجزاء النص من candidates[0].content.parts[*].text */
    private static String extract(String resp) {
        try {
            JSONObject o = new JSONObject(resp);
            JSONArray cands = o.optJSONArray("candidates");
            if (cands == null || cands.length() == 0) {
                JSONObject pf = o.optJSONObject("promptFeedback");
                if (pf != null && pf.optString("blockReason", "").length() > 0) {
                    return "الطلب اترفض من الفلتر (" + pf.optString("blockReason") + ")";
                }
                return "";
            }
            StringBuilder sb = new StringBuilder();
            JSONObject c0 = cands.getJSONObject(0);
            JSONObject content = c0.optJSONObject("content");
            if (content != null) {
                JSONArray parts = content.optJSONArray("parts");
                if (parts != null) {
                    for (int i = 0; i < parts.length(); i++) {
                        String t = parts.getJSONObject(i).optString("text", "");
                        if (t.length() > 0) { if (sb.length() > 0) sb.append("\n"); sb.append(t); }
                    }
                }
            }
            if (sb.length() == 0) {
                String fr = c0.optString("finishReason", "");
                if ("SAFETY".equals(fr) || "PROHIBITED_CONTENT".equals(fr)) return "الرد اتحجب من فلتر السلامة.";
                if (fr.length() > 0) return "مفيش نص في الرد (" + fr + ")";
            }
            return sb.toString();
        } catch (Throwable t) {
            return trim(resp);
        }
    }

    private static String trim(String s) {
        if (s == null) return "";
        s = s.trim();
        return s.length() > 400 ? s.substring(0, 400) : s;
    }

    private static String read(InputStream in) throws Exception {
        if (in == null) return "";
        BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line).append('\n');
        br.close();
        return sb.toString();
    }

    private void done(final String cbId, final boolean ok, final String text) {
        try {
            final String js = "window.__aiDone(" + JSONObject.quote(cbId) + "," + (ok ? "true" : "false")
                    + "," + JSONObject.quote(text == null ? "" : text) + ");";
            act.runOnUiThread(new Runnable() {
                @Override public void run() {
                    try { web.evaluateJavascript(js, null); } catch (Throwable ignored) {}
                }
            });
        } catch (Throwable ignored) {}
    }
}
