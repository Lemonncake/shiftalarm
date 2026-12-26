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
        return s == null ? ScheduleParser.Kind.OFF : ScheduleParser.Kind.valueOf(s);
    }

    static void setKind(Context c, LocalDate d, ScheduleParser.Kind k) {
        prefs(c).edit().putString("day:" + d, k.name()).apply();
    }

    static void saveMonth(Context c, YearMonth month, ScheduleParser.Kind[] kinds, String[] codes) {
        SharedPreferences.Editor e = prefs(c).edit();
        for (int i = 0; i < kinds.length; i++) {
            e.putString("day:" + month.atDay(i + 1), kinds[i].name());
            e.putString("code:" + month.atDay(i + 1), codes[i]); // null removes it
        }
        e.apply();
    }

    static Map<LocalDate, ScheduleParser.Kind> days(Context c) {
        Map<LocalDate, ScheduleParser.Kind> out = new TreeMap<>();
        for (Map.Entry<String, ?> e : prefs(c).getAll().entrySet()) {
            if (e.getKey().startsWith("day:")) {
                out.put(LocalDate.parse(e.getKey().substring(4)),
                        ScheduleParser.Kind.valueOf((String) e.getValue()));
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

    /** Picture of the code written in this day's cell, or null. */
    static String code(Context c, LocalDate d) {
        return prefs(c).getString("code:" + d, null);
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
            case PURPLE: return 0xFFB18CD9;
            case RED: return 0xFFFF6B6B;
            default: return 0xFF2C2C2E;
        }
    }

    static String label(ScheduleParser.Kind k) {
        String n = k.name();
        return n.charAt(0) + n.substring(1).toLowerCase(java.util.Locale.US);
    }
}
