package com.ebad.alrahman.notif;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.HashMap;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * خط ثماهية مش بيتحط في الحزمة كملف خط جاهز: بيتخزن مشفّر (AES-256-CTR) في
 * assets/thmanyah/*.bin، وبيتفك في الرام وقت الحاجة بس، ومبيتكتبش على القرص
 * أبدًا. اللي بيفك الـAPK بيلاقي بايتات عشوائية، مش ملف خط.
 */
final class FontVault {

    private static final byte[] KEY = hex("7987170542b98bd8ccefd19cc735f19f71b8b00d02c92d7d08afd9f9ac786ec9");

    private static final HashMap<String, byte[]> CACHE = new HashMap<String, byte[]>();

    private FontVault() {}

    /** بيرجّع بايتات الخط مفكوكة في الرام، أو null لو حصلت مشكلة. */
    static synchronized byte[] get(Context ctx, String name) {
        if (name == null) return null;
        if (name.indexOf('/') >= 0 || name.indexOf("..") >= 0) return null;
        byte[] done = CACHE.get(name);
        if (done != null) return done;
        /* [1.55] Alexandria مش مشفّر: بيتقرأ من assets زي ما هو، عشان كل الخطوط
           تتحمّل من نفس المسار (مش file:// منفصل) وما يحصلش fallback صامت. */
        if (name.startsWith("alexandria")) {
            InputStream ain = null;
            try {
                ain = ctx.getAssets().open("alexandria.woff2");
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int k;
                while ((k = ain.read(buf)) > 0) bo.write(buf, 0, k);
                byte[] raw = bo.toByteArray();
                CACHE.put(name, raw);
                return raw;
            } catch (Throwable t) {
                return null;
            } finally {
                if (ain != null) { try { ain.close(); } catch (Throwable t) {} }
            }
        }
        byte[] plain = null;
        InputStream in = null;
        try {
            String file = name.endsWith(".bin") ? name : name.replace(".woff2", ".bin");
            in = ctx.getAssets().open("thmanyah/" + file);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            Cipher ci = Cipher.getInstance("AES/CTR/NoPadding");
            ci.init(Cipher.DECRYPT_MODE, new SecretKeySpec(KEY, "AES"), new IvParameterSpec(iv(name)));
            plain = ci.doFinal(bo.toByteArray());
        } catch (Throwable t) {
            plain = null;
        } finally {
            if (in != null) { try { in.close(); } catch (Throwable t) {} }
        }
        if (plain != null) CACHE.put(name, plain);
        return plain;
    }

    private static byte[] iv(String name) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] h = md.digest((name + "|ebad-font-v1").getBytes("UTF-8"));
        byte[] v = new byte[16];
        System.arraycopy(h, 0, v, 0, 16);
        return v;
    }

    private static byte[] hex(String s) {
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }
}
