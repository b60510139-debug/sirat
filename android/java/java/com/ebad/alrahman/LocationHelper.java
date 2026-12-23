package com.ebad.alrahman;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * موقع واحد بس، تقريبي، وبعدين نقفل.
 *
 * مش تتبّع: بنجيب آخر موقع معروف، ولو مش موجود أو قديم بنطلب قراءة واحدة ونشيل التحديثات فورًا.
 * إذن ACCESS_COARSE_LOCATION بس، والطلب بيطلع من الأكتيفيتي بعد شاشة تبرير قصيرة، ولو المستخدم
 * رفض مرة ومش هيتسأل تاني بنقول له بوضوح ونرجّعه للمحافظة اليدوية — من غير أي لوب طلبات.
 */
public final class LocationHelper {

    public static final int REQ_COARSE = 6101;

    /** أقدم من كده مايتعتمدش كآخر موقع. */
    private static final long MAX_AGE_MS = 10 * 60 * 1000L;
    /** لو الجهاز ماردّش في المدة دي بنقفل ونقول فشل. */
    private static final long TIMEOUT_MS = 12 * 1000L;

    public interface Callback {
        void ok(double lat, double lon, float accuracy);
        void fail(String reason);   // "denied" | "unavailable" | "timeout"
    }

    private static Callback pending;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static LocationManager manager;
    private static LocationListener listener;
    private static CancellationSignal cancel;

    private LocationHelper() {}

    public static boolean hasPermission(Context c) {
        if (Build.VERSION.SDK_INT < 23) return true;
        return c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    /** يبدأ الطلب. بيرجّع "started" أو "denied" فورًا؛ النتيجة الحقيقية بتيجي على الكول باك. */
    public static String request(final Activity a, final Callback cb) {
        if (!hasPermission(a)) {
            boolean askedBefore = prefs(a).getBoolean("loc_asked", false);
            boolean rationale = Build.VERSION.SDK_INT < 23
                    || a.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION);
            if (askedBefore && !rationale) return "denied";   // مرفوض نهائي — مفيش سؤال تاني
            pending = cb;
            explain(a, new Runnable() {
                @Override public void run() { ask(a); }
            }, new Runnable() {
                @Override public void run() { fail("denied"); }
            });
            return "started";
        }
        return fetch(a, cb);
    }

    /** نتيجة طلب الإذن من الأكتيفيتي. */
    public static void onPermissionResult(Activity a, int requestCode, String[] perms, int[] grants) {
        if (requestCode != REQ_COARSE) return;
        boolean ok = grants != null && grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED;
        if (!ok) { fail("denied"); return; }
        fetch(a, pending != null ? pending : null);
    }

    private static void ask(Activity a) {
        try {
            prefs(a).edit().putBoolean("loc_asked", true).apply();
            a.requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_COARSE);
        } catch (Throwable t) {
            fail("unavailable");
        }
    }

    private static void explain(Activity a, final Runnable yes, final Runnable no) {
        try {
            new AlertDialog.Builder(a)
                    .setTitle("موقعك الحالي")
                    .setMessage("عشان نحسب مواقيت الصلاة لمكانك بدقة. بناخد موقعك التقريبي مرة واحدة بس، ومش بنتابعه.")
                    .setPositiveButton("موافق", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) { yes.run(); }
                    })
                    .setNegativeButton("مش دلوقتي", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) { no.run(); }
                    })
                    .show();
        } catch (Throwable t) {
            yes.run();
        }
    }

    /** آخر موقع معروف، وإلا قراءة واحدة. */
    private static String fetch(final Activity a, final Callback cb) {
        if (cb == null) return "unavailable";
        manager = (LocationManager) a.getSystemService(Context.LOCATION_SERVICE);
        if (manager == null) { cb.fail("unavailable"); return "unavailable"; }

        List<String> providers = new ArrayList<String>();
        for (String p : new String[]{LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
            try { if (manager.isProviderEnabled(p)) providers.add(p); } catch (Throwable ignored) {}
        }
        if (providers.isEmpty()) { cb.fail("unavailable"); return "unavailable"; }

        Location best = null;
        for (String p : providers) {
            try {
                Location l = manager.getLastKnownLocation(p);
                if (l == null) continue;
                if (best == null || l.getTime() > best.getTime()) best = l;
            } catch (Throwable ignored) {}
        }
        if (best != null && System.currentTimeMillis() - best.getTime() <= MAX_AGE_MS) {
            cb.ok(best.getLatitude(), best.getLongitude(), best.getAccuracy());
            return "started";
        }

        pending = cb;
        final String provider = providers.get(0);
        armTimeout();
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                cancel = new CancellationSignal();
                manager.getCurrentLocation(provider, cancel, a.getMainExecutor(), new Consumer<Location>() {
                    @Override public void accept(Location l) {
                        if (l == null) { fail("unavailable"); return; }
                        done(l);
                    }
                });
            } else {
                listener = new LocationListener() {
                    @Override public void onLocationChanged(Location l) { done(l); }
                    @Override public void onStatusChanged(String p, int s, Bundle b) {}
                    @Override public void onProviderEnabled(String p) {}
                    @Override public void onProviderDisabled(String p) { fail("unavailable"); }
                };
                manager.requestSingleUpdate(provider, listener, Looper.getMainLooper());
            }
        } catch (SecurityException se) {
            fail("denied");
        } catch (Throwable t) {
            fail("unavailable");
        }
        return "started";
    }

    private static void armTimeout() {
        MAIN.postDelayed(new Runnable() {
            @Override public void run() { fail("timeout"); }
        }, TIMEOUT_MS);
    }

    private static void done(Location l) {
        stopUpdates();
        Callback cb = pending;
        pending = null;
        if (cb != null && l != null) cb.ok(l.getLatitude(), l.getLongitude(), l.getAccuracy());
        else if (cb != null) cb.fail("unavailable");
    }

    private static void fail(String reason) {
        stopUpdates();
        Callback cb = pending;
        pending = null;
        if (cb != null) cb.fail(reason);
    }

    /** أول ما نوصل، بنشيل كل تحديث — مفيش تتبّع مستمر. */
    private static void stopUpdates() {
        MAIN.removeCallbacksAndMessages(null);
        try { if (cancel != null) { cancel.cancel(); cancel = null; } } catch (Throwable ignored) {}
        try { if (listener != null && manager != null) { manager.removeUpdates(listener); } } catch (Throwable ignored) {}
        listener = null;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("ebad_notif", Context.MODE_PRIVATE);
    }
}
