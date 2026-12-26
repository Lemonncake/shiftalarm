package com.example.shiftalarm;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

/** Calendar of shifts plus one alarm time per colour. */
public class MainActivity extends Activity {
    private YearMonth month = YearMonth.now();
    private LinearLayout page;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) month = YearMonth.parse(state.getString("month"));
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        FrameLayout root = new FrameLayout(this);
        root.setFitsSystemWindows(true);
        ScrollView scroll = new ScrollView(this);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(24, 24, 24, 24);
        scroll.addView(page);
        root.addView(scroll);
        setContentView(root);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == 2 && result == RESULT_OK && data != null) {
            month = YearMonth.parse(data.getStringExtra("month"));
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("month", month.toString());
    }

    @Override
    protected void onResume() {
        super.onResume();
        Scheduler.reschedule(this);
        draw();
    }

    private void changed() {
        Scheduler.reschedule(this);
        draw();
    }

    private void draw() {
        page.removeAllViews();
        warnings();
        awakeButton();
        page.addView(button("Import schedule picture",
                () -> startActivityForResult(new Intent(this, ImportActivity.class), 2)));

        LinearLayout header = new LinearLayout(this);
        header.addView(button("<", () -> { month = month.minusMonths(1); draw(); }), 150, -2);
        TextView title = text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)), 20);
        title.setGravity(Gravity.CENTER);
        header.addView(title, new LinearLayout.LayoutParams(0, -1, 1));
        header.addView(button(">", () -> { month = month.plusMonths(1); draw(); }), 150, -2);
        page.addView(header);

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(7);
        int width = (getResources().getDisplayMetrics().widthPixels - 48) / 7;
        for (String s : new String[] {"Mo", "Tu", "We", "Th", "Fr", "Sa", "Su"}) {
            TextView t = text(s, 14);
            t.setGravity(Gravity.CENTER);
            grid.addView(t, width, -2);
        }
        for (int i = 1; i < month.atDay(1).getDayOfWeek().getValue(); i++) {
            grid.addView(new TextView(this), width, 1);
        }
        for (int d = 1; d <= month.lengthOfMonth(); d++) {
            grid.addView(day(month.atDay(d), width), width, (int) (width * 1.45));
        }
        page.addView(grid);

        page.addView(text("First alarm for each colour", 18));
        for (ScheduleParser.Kind k : ScheduleParser.Kind.values()) {
            if (k != ScheduleParser.Kind.OFF) page.addView(timeRow(k));
        }

        int step = Store.interval(this);
        page.addView(button(step == 0 ? "Repeat: single alarm"
                : "Repeat: every " + step + " min for 2 hours", () -> {
            int[] steps = {0, 5, 10, 15, 20, 30};
            String[] names = new String[steps.length];
            for (int i = 0; i < steps.length; i++) {
                names[i] = steps[i] == 0 ? "Single alarm" : "Every " + steps[i] + " min";
            }
            new AlertDialog.Builder(this)
                    .setTitle("Repeat for 2 hours")
                    .setItems(names, (dialog, i) -> {
                        Store.setInterval(this, steps[i]);
                        changed();
                    })
                    .show();
        }));

        page.addView(button("Test alarm in 10 seconds", () -> {
            if (!Scheduler.canSchedule(this)) return;
            Scheduler.setAt(this, "test", System.currentTimeMillis() + 10_000);
            Toast.makeText(this, "Lock the phone and wait", Toast.LENGTH_LONG).show();
        }));
    }

    private void warnings() {
        if (!Scheduler.canSchedule(this) && Build.VERSION.SDK_INT >= 31) {
            page.addView(button("Alarms are blocked. Tap to allow",
                    () -> settings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)));
        }
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (!nm.areNotificationsEnabled()) {
            page.addView(button("Notifications are off. Tap to allow", () -> startActivity(
                    new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()))));
        }
        if (Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent()) {
            page.addView(button("Full-screen alarm is off. Tap to allow",
                    () -> settings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)));
        }
        StringBuilder missing = new StringBuilder();
        for (Map.Entry<LocalDate, ScheduleParser.Kind> e : Store.days(this).entrySet()) {
            ScheduleParser.Kind k = e.getValue();
            boolean shift = k == ScheduleParser.Kind.GREEN || k == ScheduleParser.Kind.ORANGE
                    || k == ScheduleParser.Kind.BLUE;
            if (shift && !e.getKey().isBefore(LocalDate.now()) && Store.time(this, k) < 0
                    && missing.indexOf(Store.label(k)) < 0) {
                missing.append(' ').append(Store.label(k));
            }
        }
        if (missing.length() > 0) {
            TextView t = text("No alarm will ring for these shifts until you set a time:" + missing, 16);
            t.setTextColor(0xFFFF8A80);
            page.addView(t);
        }
    }

    private void awakeButton() {
        int left = Scheduler.remainingToday(this);
        if (left == 0) return;
        if (Store.awake(this, LocalDate.now())) {
            page.addView(button("Today's alarms are off. Turn back on", () -> {
                Scheduler.undoAwake(this);
                draw();
            }));
            return;
        }
        Button b = button("I'm awake: turn off today's alarms (" + left + " left)", () -> {
            Scheduler.awake(this);
            startService(new Intent(this, AlarmService.class).setAction(AlarmService.STOP));
            draw();
        });
        b.setTextSize(18);
        page.addView(b, -1, 200);
    }

    private void settings(String action) {
        startActivity(new Intent(action, Uri.parse("package:" + getPackageName())));
    }

    private TextView day(LocalDate date, int width) {
        ScheduleParser.Kind k = Store.kind(this, date);
        int minutes = k == ScheduleParser.Kind.OFF ? -1 : Store.time(this, k);
        TextView t = text(date.getDayOfMonth()
                + (minutes < 0 ? "" : "\n" + Store.format(minutes)), 13);
        t.setGravity(Gravity.CENTER);
        t.setBackgroundColor(Store.color(k));
        t.setTextColor(k == ScheduleParser.Kind.OFF ? 0xFFEEEEEE : 0xFF111111);
        t.setPadding(0, 4, 0, 4);
        String code = k == ScheduleParser.Kind.OFF ? null : Store.code(this, date);
        // Two-word codes go on two lines so they fit the narrow cell.
        if (code != null) t.append("\n" + code.replace(' ', '\n'));
        if (date.equals(LocalDate.now())) t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setOnClickListener(v -> {
            ScheduleParser.Kind[] kinds = ScheduleParser.Kind.values();
            String[] names = new String[kinds.length];
            for (int i = 0; i < kinds.length; i++) names[i] = Store.label(kinds[i]);
            new AlertDialog.Builder(this)
                    .setTitle(date.toString())
                    .setItems(names, (dialog, i) -> {
                        Store.setKind(this, date, kinds[i]);
                        changed();
                    })
                    .setNeutralButton("Change code", (dialog, i) -> chooseCode(date))
                    .show();
        });
        return t;
    }

    private void chooseCode(LocalDate date) {
        String[] names = new String[Recognizer.CODES.length + 1];
        names[0] = "No code";
        System.arraycopy(Recognizer.CODES, 0, names, 1, Recognizer.CODES.length);
        new AlertDialog.Builder(this)
                .setTitle("Code for " + date)
                .setItems(names, (dialog, i) -> {
                    Store.setCode(this, date, i == 0 ? null : names[i]);
                    draw();
                })
                .show();
    }

    private LinearLayout timeRow(ScheduleParser.Kind k) {
        LinearLayout row = new LinearLayout(this);
        int minutes = Store.time(this, k);
        TextView name = text(Store.label(k), 16);
        name.setBackgroundColor(Store.color(k));
        name.setTextColor(0xFF111111);
        name.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(name, new LinearLayout.LayoutParams(0, -1, 1));
        row.addView(button(minutes < 0 ? "No alarm" : Store.format(minutes), () -> {
            int start = minutes < 0 ? 7 * 60 : minutes;
            new TimePickerDialog(this, (view, h, m) -> {
                Store.setTime(this, k, h * 60 + m);
                changed();
            }, start / 60, start % 60, true).show();
        }), 300, -2);
        row.addView(button("Off", () -> { Store.setTime(this, k, -1); changed(); }), 180, -2);
        return row;
    }

    private TextView text(String s, int size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(0xFFEEEEEE);
        t.setPadding(8, 8, 8, 8);
        return t;
    }

    private Button button(String s, Runnable action) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        return b;
    }
}
