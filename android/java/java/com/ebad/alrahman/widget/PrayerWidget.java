package com.ebad.alrahman.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.RemoteViews;

import com.ebad.alrahman.MainActivity;
import com.ebad.alrahman.R;
import com.ebad.alrahman.notif.NotifPrefs;
import com.ebad.alrahman.notif.PrayerTimes;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * ويدجت الشاشة الرئيسية: الصلاة القادمة ومواقيت اليوم.
 *
 * بيقرا من حاسبة المواقيت الأوفلاين (PrayerTimes) ومن إعدادات المكان المحفوظة، مش من الويب فيو،
 * فبيشتغل حتى لو التطبيق مقفول ومفيش نت. مفيش خدمة جديدة ولا جدولة جديدة: بيتحدّث من نفس
 * NotifScheduler في كل مرة بيعيد تسليح المنبهات، وبياخد updatePeriodMillis كشبكة أمان.
 */
public class PrayerWidget extends AppWidgetProvider {

    /** عرض أقل من كده = مقاس 2x2 (الصلاة الجاية بس)، وأكبر = 4x2 (الجاية + الخمسة). */
    private static final int WIDE_MIN_WIDTH_DP = 220;

    private static final int[] IDX = {
            PrayerTimes.FAJR, PrayerTimes.DHUHR, PrayerTimes.ASR, PrayerTimes.MAGHRIB, PrayerTimes.ISHA};

    private static final String[] PRAYER_NAME = {"الفجر", "الظهر", "العصر", "المغرب", "العشاء"};

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) render(c, m, id);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle opts) {
        render(c, m, id);
    }

    /** بينادى من NotifScheduler بعد كل إعادة تسليح، ومن BootReceiver ومن AlarmReceiver معاها. */
    public static void update(Context c) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            int[] ids = m.getAppWidgetIds(new ComponentName(c, PrayerWidget.class));
            if (ids == null) return;
            for (int id : ids) render(c, m, id);
        } catch (Throwable ignored) {
        }
    }

    private static void render(Context c, AppWidgetManager m, int id) {
        try {
            int w = 0;
            try {
                Bundle o = m.getAppWidgetOptions(id);
                if (o != null) w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
            } catch (Throwable ignored) {
            }
            boolean wide = w >= WIDE_MIN_WIDTH_DP;

            PrayerTimes.Method meth = PrayerTimes.method(NotifPrefs.method(c), NotifPrefs.school(c));
            double lat = NotifPrefs.lat(c), lng = NotifPrefs.lng(c);
            long now = System.currentTimeMillis();

            Calendar today = Calendar.getInstance();
            long[] t = PrayerTimes.forDate(today, lat, lng, meth);

            int nextI = -1;
            long nextAt = 0;
            for (int i = 0; i < IDX.length; i++) {
                long at = t[IDX[i]];
                if (at != Long.MIN_VALUE && at > now) { nextI = i; nextAt = at; break; }
            }
            boolean tomorrow = false;
            if (nextI < 0) {
                Calendar tm = Calendar.getInstance();
                tm.add(Calendar.DAY_OF_YEAR, 1);
                long[] n = PrayerTimes.forDate(tm, lat, lng, meth);
                nextI = 0;
                nextAt = n[PrayerTimes.FAJR];
                tomorrow = true;
            }

            RemoteViews rv = new RemoteViews(c.getPackageName(),
                    wide ? R.layout.widget_wide : R.layout.widget_compact);
            rv.setTextViewText(R.id.w_name, nextI >= 0 ? PRAYER_NAME[nextI] : "—");
            rv.setTextViewText(R.id.w_time, nextAt > 0 ? clock(nextAt) : "—");

            if (wide) {
                rv.removeAllViews(R.id.w_row);
                for (int i = 0; i < IDX.length; i++) {
                    RemoteViews cell = new RemoteViews(c.getPackageName(), R.layout.widget_cell);
                    cell.setTextViewText(R.id.c_name, PRAYER_NAME[i]);
                    cell.setTextViewText(R.id.c_time, t[IDX[i]] != Long.MIN_VALUE ? clockShort(t[IDX[i]]) : "—");
                    rv.addView(R.id.w_row, cell);
                }
            } else {
                rv.setTextViewText(R.id.w_sub, tomorrow ? "غدًا" : "");
            }

            rv.setOnClickPendingIntent(R.id.w_root, openPrayer(c, id));
            m.updateAppWidget(id, rv);
        } catch (Throwable ignored) {
        }
    }

    /** الضغط بيفتح التطبيق على صفحة المواقيت، مش الرئيسية. */
    private static PendingIntent openPrayer(Context c, int id) {
        Intent i = new Intent(c, MainActivity.class);
        i.putExtra(MainActivity.EXTRA_ROUTE, "#/prayer");
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getActivity(c, 5000 + id, i, flags);
    }

    /** نفس الوقت من غير «ص/م»: خانات اليوم الخمسة ضيقة، والعلامة موجودة في الوقت الكبير فوق. */
    private static String clockShort(long at) {
        return new SimpleDateFormat("h:mm", new Locale("ar", "EG")).format(new Date(at));
    }

    private static String clock(long at) {
        SimpleDateFormat f = new SimpleDateFormat("h:mm", new Locale("ar", "EG"));
        Calendar k = Calendar.getInstance();
        k.setTime(new Date(at));
        String suffix = k.get(Calendar.HOUR_OF_DAY) < 12 ? " ص" : " م";
        return f.format(new Date(at)) + suffix;
    }
}
