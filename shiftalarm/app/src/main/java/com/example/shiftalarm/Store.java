package com.example.shiftalarm;

import android.content.Context;
import android.content.SharedPreferences;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;
import java.util.TreeMap;

/** Shifts and alarm times. Device-protected so alarms survive a reboot before unlock. */
final class Store {
    static SharedPreferences prefs(Context c) {
        return c.createDeviceProtectedStorageContext()
                .getSharedPreferences("shifts", Context.MODE_PRIVATE);
    }

    static ScheduleParser.Kind kind(Context c, LocalDate d) {
        String s = prefs(c).getString("day:" + d, null);
        return parse(s);
    }

    /** Also reads values saved by older versions (PURPLE, RED) as OFF. */
    private static ScheduleParser.Kind parse(String s) {
        for (ScheduleParser.Kind k : ScheduleParser.Kind.values()) {
            if (k.name().equals(s)) return k;
        }
        return ScheduleParser.Kind.OFF;
    }

    /** The letter shown on the calendar for the Д/Н schedule, or null. */
    static String letter(ScheduleParser.Kind k) {
        if (k == ScheduleParser.Kind.DAY) return "Д";
        return k == ScheduleParser.Kind.NIGHT ? "Н" : null;
    }

    static void setKind(Context c, LocalDate d, ScheduleParser.Kind k) {
        prefs(c).edit().putString("day:" + d, k.name()).apply();
    }

    static void saveMonth(Context c, YearMonth month, ScheduleParser.Kind[] kinds,
                          String[] codes, String[] shapes) {
        SharedPreferences.Editor e = prefs(c).edit();
        for (int i = 0; i < month.lengthOfMonth(); i++) {
            LocalDate d = month.atDay(i + 1);
            boolean read = i < kinds.length;
            e.putString("day:" + d, read ? kinds[i].name() : ScheduleParser.Kind.OFF.name());
            e.putString("text:" + d, read ? codes[i] : null); // null removes it
            e.putString("shape:" + d, read ? shapes[i] : null);
            e.remove("code:" + d); // pictures saved by version 1.1
        }
        e.apply();
    }

    static Map<LocalDate, ScheduleParser.Kind> days(Context c) {
        Map<LocalDate, ScheduleParser.Kind> out = new TreeMap<>();
        for (Map.Entry<String, ?> e : prefs(c).getAll().entrySet()) {
            if (e.getKey().startsWith("day:")) {
                out.put(LocalDate.parse(e.getKey().substring(4)),
                        parse((String) e.getValue()));
            }
        }
        return out;
    }

    /** Alarm time in minutes after midnight, or -1 for no alarm. */
    static int time(Context c, ScheduleParser.Kind k) {
        return prefs(c).getInt("time:" + k.name(), -1);
    }

    static void setTime(Context c, ScheduleParser.Kind k, int minutes) {
        prefs(c).edit().putInt("time:" + k.name(), minutes).apply();
    }

    /** The duty code of this day, or null. */
    static String code(Context c, LocalDate d) {
        return prefs(c).getString("text:" + d, null);
    }

    /** Corrects a code, and remembers what that cell looked like for later imports. */
    static void setCode(Context c, LocalDate d, String code) {
        SharedPreferences.Editor e = prefs(c).edit().putString("text:" + d, code);
        String shape = prefs(c).getString("shape:" + d, null);
        if (shape != null && code != null) e.putString("learned:" + shape, code);
        e.apply();
    }

    static Recognizer recognizer(Context c) {
        Recognizer r = new Recognizer();
        for (String[] t : Templates.ALL) r.add(t[0], Recognizer.Glyph.decode(t[1]));
        for (Map.Entry<String, ?> e : prefs(c).getAll().entrySet()) {
            if (e.getKey().startsWith("learned:")) {
                r.add((String) e.getValue(), Recognizer.Glyph.decode(e.getKey().substring(8)));
            }
        }
        return r;
    }

    /** Minutes between alarms in a series; 0 means a single alarm. */
    static int interval(Context c) {
        return prefs(c).getInt("interval", 10);
    }

    static void setInterval(Context c, int minutes) {
        prefs(c).edit().putInt("interval", minutes).apply();
    }

    /** True if "I'm awake" was pressed for this day. */
    static boolean awake(Context c, LocalDate d) {
        return d.toString().equals(prefs(c).getString("awake", null));
    }

    static String format(int minutes) {
        return String.format(java.util.Locale.US, "%02d:%02d", minutes / 60, minutes % 60);
    }

    static int color(ScheduleParser.Kind k) {
        switch (k) {
            case GREEN: return 0xFF92D050;
            case ORANGE: return 0xFFFFC000;
            case BLUE: return 0xFF8EA9DB;
            case DAY: return 0xFFFFE082;
            case NIGHT: return 0xFF8496B0;
            default: return Ui.SURFACE;
        }
    }

    static String label(Context c, ScheduleParser.Kind k) {
        switch (k) {
            case GREEN: return c.getString(R.string.green);
            case ORANGE: return c.getString(R.string.orange);
            case BLUE: return c.getString(R.string.blue);
            case DAY: return c.getString(R.string.day_shift);
            case NIGHT: return c.getString(R.string.night_shift);
            default: return c.getString(R.string.day_off);
        }
    }
}
