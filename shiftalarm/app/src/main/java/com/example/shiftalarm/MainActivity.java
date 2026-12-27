package com.example.shiftalarm;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Typeface;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Map;

/** Calendar of shifts, with everything else in the slide-in menu. */
public class MainActivity extends Activity {
    private static final int IMPORT = 2, RINGTONE = 3, AUDIO = 4;

    private YearMonth month = YearMonth.now();
    private LinearLayout page, menu;
    private DrawerView drawer;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Ui.localize(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String shown = state != null ? state.getString("month") : getIntent().getStringExtra("month");
        if (shown != null) month = YearMonth.parse(shown);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 1);
        }

        page = column(12);
        ScrollView content = new ScrollView(this);
        content.addView(page);

        menu = column(16);
        ScrollView panel = new ScrollView(this);
        panel.setBackground(Ui.rounded(this, Ui.SURFACE, 28));
        panel.setClipToOutline(true);
        panel.addView(menu);

        drawer = new DrawerView(this, content, panel);
        drawer.setFitsSystemWindows(true);
        setContentView(drawer);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (drawer.isOpen()) drawer.close(); else super.onBackPressed();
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

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null) return;
        if (request == IMPORT) {
            month = YearMonth.parse(data.getStringExtra("month"));
        } else if (request == RINGTONE) {
            Uri uri = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
            if (uri != null) saveSound(uri, ringtoneName(uri));
        } else if (request == AUDIO && data.getData() != null) {
            saveSound(data.getData(), fileName(data.getData()));
        }
    }

    private void changed() {
        Scheduler.reschedule(this);
        draw();
    }

    private void draw() {
        drawPage();
        drawMenu();
    }

    // ---- the calendar page

    private void drawPage() {
        page.removeAllViews();

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView burger = round("\u2630", () -> drawer.open());
        burger.setContentDescription(getString(R.string.menu));
        bar.addView(burger, dp(48), dp(48));
        String name = month.format(DateTimeFormatter.ofPattern("LLLL yyyy", Ui.locale(this)));
        TextView title = Ui.text(this,
                name.substring(0, 1).toUpperCase(Ui.locale(this)) + name.substring(1), 20, Ui.TEXT);
        title.setGravity(Gravity.CENTER);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(round("\u2039", () -> { month = month.minusMonths(1); draw(); }), dp(48), dp(48));
        bar.addView(round("\u203A", () -> { month = month.plusMonths(1); draw(); }), dp(48), dp(48));
        page.addView(bar);

        warnings();
        awakeButton();

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(7);
        int cell = (getResources().getDisplayMetrics().widthPixels - dp(24)) / 7;
        for (DayOfWeek day : DayOfWeek.values()) {
            TextView t = Ui.text(this,
                    day.getDisplayName(TextStyle.SHORT_STANDALONE, Ui.locale(this)), 13, Ui.MUTED);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(8), 0, dp(4));
            grid.addView(t, cell, -2);
        }
        for (int i = 1; i < month.atDay(1).getDayOfWeek().getValue(); i++) {
            grid.addView(new TextView(this), cell, 1);
        }
        boolean any = false;
        for (int d = 1; d <= month.lengthOfMonth(); d++) {
            LocalDate date = month.atDay(d);
            any |= Store.kind(this, date) != ScheduleParser.Kind.OFF;
            GridLayout.LayoutParams p = new GridLayout.LayoutParams();
            p.width = cell - dp(4);
            p.height = (int) (cell * 1.5);
            p.setMargins(dp(2), dp(2), dp(2), dp(2));
            p.setGravity(Gravity.TOP);
            grid.addView(day(date), p);
        }
        page.addView(grid);
        if (!any) {
            TextView hint = Ui.text(this, getString(R.string.empty_month), 15, Ui.MUTED);
            hint.setGravity(Gravity.CENTER);
            hint.setPadding(dp(16), dp(16), dp(16), dp(16));
            page.addView(hint);
        }
    }

    private TextView day(LocalDate date) {
        ScheduleParser.Kind k = Store.kind(this, date);
        boolean off = k == ScheduleParser.Kind.OFF;
        int minutes = off ? -1 : Store.time(this, k);
        TextView t = Ui.text(this, date.getDayOfMonth()
                + (minutes < 0 ? "" : "\n" + Store.format(minutes)), 12, off ? Ui.TEXT : 0xFF111111);
        t.setGravity(Gravity.CENTER);
        String code = off ? null : Store.letter(k);
        if (!off && code == null) code = Store.code(this, date);
        // Two-word codes go on two lines so they fit the narrow cell.
        if (code != null) t.append("\n" + code.replace(' ', '\n'));
        t.setBackground(Ui.touchable(this, Store.color(k), 12));
        if (date.equals(LocalDate.now())) {
            t.setTypeface(null, Typeface.BOLD);
            android.graphics.drawable.GradientDrawable ring = Ui.rounded(this, Store.color(k), 12);
            ring.setStroke(dp(2), Ui.ACCENT);
            t.setBackground(ring);
        }
        t.setOnClickListener(v -> {
            ScheduleParser.Kind[] kinds = ScheduleParser.Kind.values();
            String[] names = new String[kinds.length];
            for (int i = 0; i < kinds.length; i++) names[i] = Store.label(this, kinds[i]);
            new AlertDialog.Builder(this)
                    .setTitle(dayName(date))
                    .setItems(names, (dialog, i) -> {
                        Store.setKind(this, date, kinds[i]);
                        changed();
                    })
                    .setNeutralButton(R.string.change_code, (dialog, i) -> chooseCode(date))
                    .show();
        });
        return t;
    }

    private String dayName(LocalDate date) {
        return date.format(DateTimeFormatter.ofPattern("d MMMM", Ui.locale(this)));
    }

    private void chooseCode(LocalDate date) {
        String[] names = new String[Recognizer.CODES.length + 1];
        names[0] = getString(R.string.no_code);
        System.arraycopy(Recognizer.CODES, 0, names, 1, Recognizer.CODES.length);
        new AlertDialog.Builder(this)
                .setTitle(dayName(date))
                .setItems(names, (dialog, i) -> {
                    Store.setCode(this, date, i == 0 ? null : names[i]);
                    draw();
                })
                .show();
    }

    private void warnings() {
        if (!Scheduler.canSchedule(this) && Build.VERSION.SDK_INT >= 31) {
            warning(getString(R.string.blocked),
                    () -> settings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM));
        }
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (!nm.areNotificationsEnabled()) {
            warning(getString(R.string.notifications_off), () -> startActivity(
                    new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())));
        }
        if (Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent()) {
            warning(getString(R.string.fullscreen_off),
                    () -> settings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT));
        }
        StringBuilder missing = new StringBuilder();
        for (Map.Entry<LocalDate, ScheduleParser.Kind> e : Store.days(this).entrySet()) {
            ScheduleParser.Kind k = e.getValue();
            if (k != ScheduleParser.Kind.OFF && !e.getKey().isBefore(LocalDate.now())
                    && Store.time(this, k) < 0 && missing.indexOf(Store.label(this, k)) < 0) {
                if (missing.length() > 0) missing.append(", ");
                missing.append(Store.label(this, k));
            }
        }
        if (missing.length() > 0) {
            warning(getString(R.string.missing_times, missing.toString()), () -> drawer.open());
        }
    }

    private void warning(String text, Runnable action) {
        add(page, Ui.button(this, text, Ui.ERROR, Ui.TEXT, action));
    }

    private void awakeButton() {
        int left = Scheduler.remainingToday(this);
        if (left == 0) return;
        if (Store.awake(this, LocalDate.now())) {
            add(page, Ui.button(this, getString(R.string.awake_undo), Ui.RAISED, Ui.TEXT, () -> {
                Scheduler.undoAwake(this);
                draw();
            }));
            return;
        }
        add(page, Ui.button(this, getString(R.string.awake, left), Ui.ACCENT, Ui.ON_ACCENT, () -> {
            Scheduler.awake(this);
            startService(new Intent(this, AlarmService.class).setAction(AlarmService.STOP));
            draw();
        }));
    }

    private void settings(String action) {
        startActivity(new Intent(action, Uri.parse("package:" + getPackageName())));
    }

    // ---- the menu

    private void drawMenu() {
        menu.removeAllViews();
        TextView heading = Ui.text(this, getString(R.string.app_name), 22, Ui.TEXT);
        heading.setPadding(dp(8), dp(8), 0, dp(12));
        menu.addView(heading);
        add(menu, Ui.button(this, getString(R.string.import_picture), Ui.ACCENT, Ui.ON_ACCENT, () -> {
            drawer.close();
            startActivityForResult(new Intent(this, ImportActivity.class), IMPORT);
        }));

        section(R.string.alarm_times);
        // Only the shifts in the calendar, or all of them while it is empty.
        java.util.Collection<ScheduleParser.Kind> used = Store.days(this).values();
        boolean empty = used.stream().allMatch(k -> k == ScheduleParser.Kind.OFF);
        for (ScheduleParser.Kind k : ScheduleParser.Kind.values()) {
            if (k == ScheduleParser.Kind.OFF || !empty && !used.contains(k)) continue;
            int minutes = Store.time(this, k);
            TextView t = item(Store.label(this, k),
                    minutes < 0 ? getString(R.string.no_alarm) : Store.format(minutes),
                    () -> chooseTime(k));
            android.graphics.drawable.GradientDrawable dot = Ui.rounded(this, Store.color(k), 10);
            dot.setBounds(0, 0, dp(20), dp(20));
            t.setCompoundDrawables(dot, null, null, null);
            t.setCompoundDrawablePadding(dp(16));
        }

        section(R.string.settings);
        int step = Store.interval(this);
        item(getString(R.string.repeat), step == 0 ? getString(R.string.repeat_single)
                : getString(R.string.repeat_every, step), this::chooseRepeat);
        item(getString(R.string.sound), Sounds.label(this), this::chooseSound);
        String language = Store.prefs(this).getString("lang", null);
        item(getString(R.string.language), language == null ? getString(R.string.language_system)
                : language.equals("ru") ? "Русский" : "English", this::chooseLanguage);
        android.widget.Switch vibration = new android.widget.Switch(this);
        vibration.setText(R.string.vibration);
        vibration.setTextSize(15);
        vibration.setTextColor(Ui.TEXT);
        vibration.setPadding(dp(16), dp(12), dp(16), dp(12));
        vibration.setBackground(Ui.rounded(this, Ui.RAISED, 16));
        vibration.setChecked(Store.prefs(this).getBoolean("vibrate", true));
        vibration.setOnCheckedChangeListener((v, on) ->
                Store.prefs(this).edit().putBoolean("vibrate", on).apply());
        add(menu, vibration);
        add(menu, Ui.button(this, getString(R.string.test), Ui.RAISED, Ui.TEXT, () -> {
            if (!Scheduler.canSchedule(this)) return;
            Scheduler.setAt(this, "test", System.currentTimeMillis() + 10_000);
            Toast.makeText(this, R.string.test_toast, Toast.LENGTH_LONG).show();
        }));
    }

    private void section(int title) {
        TextView t = Ui.text(this, getString(title), 13, Ui.ACCENT);
        t.setPadding(dp(8), dp(16), 0, dp(4));
        menu.addView(t);
    }

    private TextView item(String title, String value, Runnable action) {
        TextView t = Ui.text(this, title + "\n" + value, 15, Ui.TEXT);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(16), dp(10), dp(16), dp(10));
        t.setBackground(Ui.touchable(this, Ui.RAISED, 16));
        t.setOnClickListener(v -> action.run());
        add(menu, t);
        return t;
    }

    private void chooseTime(ScheduleParser.Kind k) {
        int minutes = Store.time(this, k);
        int start = minutes < 0 ? 7 * 60 : minutes;
        TimePickerDialog picker = new TimePickerDialog(this, (view, h, m) -> {
            Store.setTime(this, k, h * 60 + m);
            changed();
        }, start / 60, start % 60, true);
        picker.setButton(DialogInterface.BUTTON_NEUTRAL, getString(R.string.no_alarm), (d, which) -> {
            Store.setTime(this, k, -1);
            changed();
        });
        picker.show();
    }

    private void chooseRepeat() {
        int[] steps = {0, 5, 10, 15, 20, 30};
        String[] names = new String[steps.length];
        for (int i = 0; i < steps.length; i++) {
            names[i] = steps[i] == 0 ? getString(R.string.repeat_single)
                    : getString(R.string.repeat_every, steps[i]);
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.repeat_title)
                .setItems(names, (dialog, i) -> {
                    Store.setInterval(this, steps[i]);
                    changed();
                })
                .show();
    }

    private void chooseSound() {
        String[] names = {getString(R.string.sound_default), getString(R.string.sound_system),
                getString(R.string.sound_file), getString(R.string.sound_beep)};
        new AlertDialog.Builder(this)
                .setTitle(R.string.sound)
                .setItems(names, (dialog, i) -> {
                    if (i == 0 || i == 3) {
                        Sounds.use(this, i == 0 ? "default" : "beep", null);
                        draw();
                        return;
                    }
                    Intent intent = i == 1
                            ? new Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE,
                                            RingtoneManager.TYPE_ALARM)
                                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
                            : new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                    .addCategory(Intent.CATEGORY_OPENABLE)
                                    .setType("audio/*");
                    try {
                        startActivityForResult(intent, i == 1 ? RINGTONE : AUDIO);
                    } catch (android.content.ActivityNotFoundException e) {
                        Toast.makeText(this, R.string.sound_failed, Toast.LENGTH_LONG).show();
                    }
                })
                .show();
    }

    private void saveSound(Uri uri, String name) {
        boolean ok = Sounds.save(this, uri, name);
        Toast.makeText(this, ok ? R.string.sound_saved : R.string.sound_failed,
                Toast.LENGTH_LONG).show();
        draw();
    }

    private String ringtoneName(Uri uri) {
        try {
            return RingtoneManager.getRingtone(this, uri).getTitle(this);
        } catch (Exception e) {
            return getString(R.string.sound_custom);
        }
    }

    private String fileName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri,
                new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0);
        } catch (Exception e) {
            android.util.Log.w("ShiftAlarm", "No file name for " + uri, e);
        }
        return getString(R.string.sound_custom);
    }

    private void chooseLanguage() {
        String[] names = {getString(R.string.language_system), "English", "Русский"};
        new AlertDialog.Builder(this)
                .setTitle(R.string.language)
                .setItems(names, (dialog, i) -> {
                    if (i == 0) Store.prefs(this).edit().remove("lang").apply();
                    else Store.prefs(this).edit().putString("lang", i == 1 ? "en" : "ru").apply();
                    recreate();
                })
                .show();
    }

    // ---- small helpers

    private int dp(int value) {
        return Ui.dp(this, value);
    }

    private LinearLayout column(int padding) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(padding), dp(padding), dp(padding), dp(padding));
        return l;
    }

    private void add(LinearLayout parent, TextView child) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(0, dp(4), 0, dp(4));
        parent.addView(child, p);
    }

    private TextView round(String symbol, Runnable action) {
        TextView t = Ui.text(this, symbol, 24, Ui.TEXT);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.touchable(this, Ui.BG, 24));
        t.setOnClickListener(v -> action.run());
        return t;
    }
}
