package com.ebad.alrahman.notif;

import android.content.Context;
import android.content.res.AssetManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * قائمة أصوات الأذان اللي في البناء ده.
 *
 * القائمة مش مكتوبة في الكود: بتتقرا من assets/adhan/voices.json، والملف ده بيتولّد من
 * build/adhan-voices.json وقت البناء. النسخة العامة بتاخد subset من نفس الملف، فمفيش
 * فرق كود بين النسختين.
 *
 * كل صوت ممكن يكون له ملفين: عادي وفجر. لو ملف الفجر مش موجود في البناء، rawFajr = null،
 * والتطبيق بيشغّل الأذان العادي في الفجر (من غير ما يدّعي إنه نسخة الفجر).
 */
public final class AdhanVoices {

    public static final String ASSET = "adhan/voices.json";
    public static final String SHORT = "takbir";

    public static final class Voice {
        public final String id, label, sub, raw, rawFajr;
        public final int secs;

        Voice(String id, String label, String sub, String raw, String rawFajr, int secs) {
            this.id = id;
            this.label = label;
            this.sub = sub;
            this.raw = raw;
            this.rawFajr = rawFajr;
            this.secs = secs;
        }

        public boolean isShort() { return SHORT.equals(id); }
        public boolean hasFajr() { return rawFajr != null; }
    }

    /** أذان فجر متأكّد إن فيه «الصلاة خير من النوم» (مش لازم يكون صوت قابل للاختيار في باقي الصلوات). */
    public static final class FajrOption {
        public final String id, label, raw;
        public final int secs;
        FajrOption(String id, String label, String raw, int secs) {
            this.id = id; this.label = label; this.raw = raw; this.secs = secs;
        }
    }

    private static List<Voice> cache;
    private static List<FajrOption> fajrCache;
    /* سياسة أذان الفجر للنسخة دي (own = كل صوت بملفه، fixed = صوت واحد ثابت) */
    private static String fajrMode = "own";
    private static String fajrRaw, fajrLabel;

    private AdhanVoices() {}

    public static synchronized List<Voice> list(Context c) {
        if (cache != null) return cache;
        List<Voice> out = new ArrayList<Voice>();
        InputStream in = null;
        try {
            AssetManager am = c.getAssets();
            in = am.open(ASSET);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            JSONObject root = new JSONObject(new String(bo.toByteArray(), "UTF-8"));
            fajrMode = root.optString("fajrMode", "own");
            fajrRaw = root.isNull("fajrRaw") ? null : root.optString("fajrRaw", null);
            fajrLabel = root.optString("fajrLabel", "");
            List<FajrOption> fo = new ArrayList<FajrOption>();
            JSONArray fa = root.optJSONArray("fajrOptions");
            if (fa != null) {
                for (int i = 0; i < fa.length(); i++) {
                    JSONObject o = fa.optJSONObject(i);
                    if (o == null) continue;
                    String raw = o.optString("raw", "");
                    if (!hasRaw(c, raw)) continue;
                    fo.add(new FajrOption(o.optString("id", ""), o.optString("label", ""), raw, o.optInt("secs", 0)));
                }
            }
            fajrCache = fo;
            JSONArray arr = root.optJSONArray("voices");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String id = o.optString("id", "");
                    String raw = o.optString("raw", "");
                    if (id.length() == 0 || !hasRaw(c, raw)) continue;   // الملف مش في البناء ده
                    String fajr = o.isNull("rawFajr") ? null : o.optString("rawFajr", null);
                    if (fajr != null && !hasRaw(c, fajr)) fajr = null;
                    out.add(new Voice(id, o.optString("label", id), o.optString("sub", ""),
                            raw, fajr, o.optInt("secs", 0)));
                }
            }
        } catch (Throwable t) {
            /* مفيش ملف أو مفيش قراءة: قائمة فاضية، والشاشة بتقول كده */
        } finally {
            try { if (in != null) in.close(); } catch (Throwable t) {}
        }
        cache = out;
        return out;
    }

    private static boolean hasRaw(Context c, String name) {
        if (name == null || name.length() == 0) return false;
        return c.getResources().getIdentifier(name, "raw", c.getPackageName()) != 0;
    }

    /** خيارات أذان الفجر في البناء ده. واحد = صف واحد مش اختيار، وأكتر = قائمة بالأصوات دي بس. */
    public static List<FajrOption> fajrOptions(Context c) {
        list(c);
        if (fajrCache == null) fajrCache = new ArrayList<FajrOption>();
        return fajrCache;
    }

    public static Voice byId(Context c, String id) {
        if (id == null) return null;
        for (Voice v : list(c)) if (v.id.equals(id)) return v;
        return null;
    }

    /** الملف اللي بيتشغّل فعلاً للصلاة دي. الفجر ليه ملفه لو موجود، وإلا العادي. */
    public static Voice pick(Context c, String id, boolean fajr) {
        Voice v = byId(c, id);
        if (v == null) {
            for (Voice x : list(c)) { v = x; break; }   // أول صوت متاح
        }
        return v;
    }

    public static String rawFor(Context c, String id, boolean fajr) {
        list(c);
        if (fajr) {
            List<FajrOption> fo = fajrOptions(c);
            if (!fo.isEmpty()) {
                for (FajrOption o : fo) if (o.id.equals(id)) return o.raw;   // الصوت المختار من خيارات الفجر
                return fo.get(0).raw;                                        // واحد بس: هو ده أذان الفجر
            }
            if ("fixed".equals(fajrMode) && fajrRaw != null && hasRaw(c, fajrRaw)) return fajrRaw;
        }
        Voice v = pick(c, id, fajr);
        if (v == null) return null;
        return (fajr && v.rawFajr != null) ? v.rawFajr : v.raw;
    }

    /** اسم الصوت اللي بيتشغّل فعلاً — بيستخدم في الإشعار، ومش بيدّعي نسخة فجر مش موجودة. */
    public static String labelFor(Context c, String id, boolean fajr) {
        list(c);
        if (fajr) {
            List<FajrOption> fo = fajrOptions(c);
            if (!fo.isEmpty()) {
                for (FajrOption o : fo) if (o.id.equals(id)) return o.label;
                return fo.get(0).label;
            }
            if ("fixed".equals(fajrMode) && fajrLabel != null && fajrLabel.length() > 0) return fajrLabel;
        }
        Voice v = pick(c, id, fajr);
        return v == null ? "" : v.label;
    }

    public static String labelOf(Context c, String id) {
        Voice v = byId(c, id);
        return v == null ? "" : v.label;
    }
}
