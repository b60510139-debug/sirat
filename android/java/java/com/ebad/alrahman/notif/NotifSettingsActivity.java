package com.ebad.alrahman.notif;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;

import java.util.Locale;

/**
 * Settings screen for the alerts: on/off, the two adhkar times, the prayer sound, and how early
 * the prayer alert fires. Built in code so the module adds no layout XML to the app's build.
 */
public class NotifSettingsActivity extends Activity {

    private static final int INK = 0xFF1B2A22;
    private static final int MUTED = 0xFF5A6B60;
    private static final int GREEN = 0xFF1F4D3A;

    private Switch prayerSwitch, adhkarSwitch;
    private TextView leadLabel, statusLabel;
    /* صوت لكل صلاة: الاختيار نفسه من شاشة «صوت الأذان» في التطبيق، وهنا بنعرضه بس */
    private final java.util.List<TextView> prayerRows = new java.util.ArrayList<TextView>();
    private static final String[] PRAYER_NAMES = {"الفجر", "الظهر", "العصر", "المغرب", "العشاء"};

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("التنبيهات");

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFFF7F1E3);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(18);
        root.setPadding(pad, pad, pad, pad);
        if (Build.VERSION.SDK_INT >= 17) root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        scroll.addView(root);

        root.addView(heading("تنبيهات التطبيق"));
        root.addView(note("التنبيهات دي بتطلع من التطبيق نفسه، من غير نت، وبتفضل شغالة بعد ما تقفل التطبيق أو تعيد تشغيل الموبايل."));

        prayerSwitch = new Switch(this);
        prayerSwitch.setText("تنبيهات الصلاة الخمسة (الغردقة)");
        prayerSwitch.setTextColor(INK);
        prayerSwitch.setTextSize(16);
        prayerSwitch.setChecked(NotifPrefs.prayerOn(this));
        root.addView(prayerSwitch);

        root.addView(sectionLabel("صوت الأذان"));
        root.addView(note("لكل صلاة صوتها. التغيير والسماع من «الإعدادات ← صوت الأذان» جوّه التطبيق."));
        for (int i = 0; i < NotifPrefs.PRAYER_KEYS.length; i++) {
            TextView tx = new TextView(this);
            tx.setTextColor(INK);
            tx.setTextSize(15);
            tx.setPadding(0, dp(6), 0, dp(6));
            root.addView(tx);
            prayerRows.add(tx);
        }
        paintVoices();

        root.addView(sectionLabel("تقديم تنبيه الصلاة"));
        leadLabel = note("");
        root.addView(leadLabel);
        SeekBar lead = new SeekBar(this);
        lead.setMax(10);
        lead.setProgress(NotifPrefs.prayerLead(this));
        lead.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean fromUser) {
                NotifPrefs.setPrayerLead(NotifSettingsActivity.this, v);
                paintLead();
                if (fromUser) apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        root.addView(lead);
        paintLead();

        root.addView(sectionLabel("الأذكار"));
        adhkarSwitch = new Switch(this);
        adhkarSwitch.setText("تنبيه أذكار الصباح والمساء");
        adhkarSwitch.setTextColor(INK);
        adhkarSwitch.setTextSize(16);
        adhkarSwitch.setChecked(NotifPrefs.adhkarOn(this));
        root.addView(adhkarSwitch);

        root.addView(timeButton(NotifPrefs.morningMin(this), true));
        root.addView(timeButton(NotifPrefs.eveningMin(this), false));

        root.addView(sectionLabel("الصلاحيات"));
        statusLabel = note("");
        root.addView(statusLabel);

        Button perms = new Button(this);
        perms.setText("صلاحيات الإشعارات");
        perms.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(NotifPermissions.appNotificationSettings(NotifSettingsActivity.this));
                } catch (Exception e) {
                    Toast.makeText(NotifSettingsActivity.this, "افتح إعدادات التطبيق من إعدادات الموبايل", Toast.LENGTH_LONG).show();
                }
            }
        });
        root.addView(perms);

        /* الإعفاء من تحسين البطارية: أهم سبب بيخلي المنبّهات متضربش على تليفونات كتير */
        final TextView battState = note("");
        root.addView(battState);
        Button batt = new Button(this);
        batt.setText("إعفاء من تحسين البطارية");
        batt.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    android.content.Intent i = new android.content.Intent(
                            android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                    i.setData(android.net.Uri.parse("package:" + getPackageName()));
                    startActivity(i);
                } catch (Throwable t) {
                    try {
                        startActivity(new android.content.Intent(
                                android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                    } catch (Throwable ignored) {
                        Toast.makeText(NotifSettingsActivity.this, "افتح إعدادات البطارية من إعدادات الموبايل", Toast.LENGTH_LONG).show();
                    }
                }
            }
        });
        root.addView(batt);
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            boolean ex = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
            battState.setText(ex ? "التطبيق معفي من تحسين البطارية ✓" : "التطبيق مش معفي — النظام ممكن يأجّل المنبّهات");
        } catch (Throwable ignored) {}

        /* سجل المنبّهات: آخر تسليح، آخر ضربة، سبب آخر فشل */
        root.addView(sectionLabel("سجل المنبّهات"));
        root.addView(note(AlarmLog.summary(this)));

        prayerSwitch.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                NotifPrefs.setPrayerOn(NotifSettingsActivity.this, prayerSwitch.isChecked());
                apply();
            }
        });
        adhkarSwitch.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                NotifPrefs.setAdhkarOn(NotifSettingsActivity.this, adhkarSwitch.isChecked());
                apply();
            }
        });

        setContentView(scroll);
        com.ebad.alrahman.Insets.apply(this, scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        paintStatus();
        paintVoices();
        NotifScheduler.scheduleAll(this);
    }

    @Override
    protected void onPause() {
        /* السماع شغال من الخدمة: بنسيبه يكمّل لو المستخدم قفل الشاشة، وبنوقفه لما نسيب الشاشة */
        AdhanService.stop(this);
        super.onPause();
    }

    /** بيعرض الصوت المختار لكل صلاة، وأذان الفجر المتأكّد إن فيه «الصلاة خير من النوم». */
    private void paintVoices() {
        for (int i = 0; i < prayerRows.size(); i++) {
            String label;
            if (i == 0) {
                java.util.List<AdhanVoices.FajrOption> fo = AdhanVoices.fajrOptions(this);
                label = fo.isEmpty() ? AdhanVoices.labelOf(this, NotifPrefs.voiceFor(this, 0)) : fo.get(0).label;
            } else {
                label = AdhanVoices.labelOf(this, NotifPrefs.voiceFor(this, i));
            }
            prayerRows.get(i).setText(PRAYER_NAMES[i] + ": " + label);
        }
    }

    private void apply() {
        NotifScheduler.scheduleAll(this);
        paintStatus();
        Toast.makeText(this, "اتحفظ، والتنبيهات اتظبطت", Toast.LENGTH_SHORT).show();
    }

    private void paintLead() {
        int v = NotifPrefs.prayerLead(this);
        leadLabel.setText(v == 0 ? "التنبيه في نفس وقت الصلاة" : "التنبيه قبل الصلاة بـ " + arabic(v) + " دقيقة");
    }

    private void paintStatus() {
        StringBuilder sb = new StringBuilder();
        sb.append("تنبيه الصلاة مضبوط كمنبه في النظام — مش محتاج أي صلاحية إضافية");
        sb.append("\n");
        sb.append(NotifPermissions.ignoringBatteryOptimisation(this)
                ? "تحسين البطارية: التطبيق مستثنى"
                : "تحسين البطارية: شغال — ممكن يمنع التنبيه، استثني التطبيق من إعدادات البطارية");
        statusLabel.setText(sb.toString());
    }

    private Button timeButton(final int minutes, final boolean morning) {
        final Button b = new Button(this);
        b.setText(timeText(morning, minutes));
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int cur = morning ? NotifPrefs.morningMin(NotifSettingsActivity.this)
                        : NotifPrefs.eveningMin(NotifSettingsActivity.this);
                new TimePickerDialog(NotifSettingsActivity.this, new TimePickerDialog.OnTimeSetListener() {
                    @Override public void onTimeSet(TimePicker view, int hour, int minute) {
                        int m = hour * 60 + minute;
                        if (morning) NotifPrefs.setMorningMin(NotifSettingsActivity.this, m);
                        else NotifPrefs.setEveningMin(NotifSettingsActivity.this, m);
                        b.setText(timeText(morning, m));
                        apply();
                    }
                }, cur / 60, cur % 60, true).show();
            }
        });
        return b;
    }

    private String timeText(boolean morning, int minutes) {
        String hhmm = String.format(Locale.US, "%02d:%02d", minutes / 60, minutes % 60);
        return (morning ? "وقت أذكار الصباح: " : "وقت أذكار المساء: ") + hhmm;
    }

    private TextView heading(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(GREEN);
        t.setTextSize(20);
        t.setGravity(Gravity.START);
        t.setPadding(0, 0, 0, dp(8));
        return t;
    }

    private TextView sectionLabel(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(GREEN);
        t.setTextSize(15);
        t.setPadding(0, dp(16), 0, dp(4));
        return t;
    }

    private TextView note(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(MUTED);
        t.setTextSize(13);
        t.setLineSpacing(dp(3), 1f);
        return t;
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private String arabic(int n) {
        String s = String.valueOf(n);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            out.append(ch >= '0' && ch <= '9' ? (char) ('\u0660' + (ch - '0')) : ch);
        }
        return out.toString();
    }
}
