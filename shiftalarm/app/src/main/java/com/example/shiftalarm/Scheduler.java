package com.example.shiftalarm;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class Scheduler {
    static boolean canSchedule(Context c) {
        return Build.VERSION.SDK_INT < 31
                || c.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    private static PendingIntent intent(Context c, String id) {
        Intent i = new Intent(c, AlarmReceiver.class).setData(Uri.parse("shiftalarm://" + id));
        return PendingIntent.getBroadcast(c, 0, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void setAt(Context c, String id, long millis) {
        if (!canSchedule(c)) return;
        PendingIntent show = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        c.getSystemService(AlarmManager.class)
                .setAlarmClock(new AlarmManager.AlarmClockInfo(millis, show), intent(c, id));
    }

    /** Android allows 500 pending alarms per app; the rest are added as these ring. */
    private static final int MAX_PENDING = 200;
    private static final int SERIES_MINUTES = 120;

    /** Cancels every day alarm and sets the next ones from the stored shifts. */
    static void reschedule(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        for (String id : Store.prefs(c).getStringSet("scheduled", new HashSet<>())) {
            am.cancel(intent(c, id));
        }
        Set<String> ids = new HashSet<>();
        if (canSchedule(c)) {
            long now = System.currentTimeMillis();
            for (Map.Entry<LocalDate, ScheduleParser.Kind> e : Store.days(c).entrySet()) {
                LocalDate day = e.getKey();
                if (Store.awake(c, day)) continue;
                for (long at : times(c, day, e.getValue())) {
                    if (at <= now || ids.size() >= MAX_PENDING) continue;
                    String id = "day/" + day + "/" + at;
                    setAt(c, id, at);
                    ids.add(id);
                }
            }
        }
        Store.prefs(c).edit().putStringSet("scheduled", ids).apply();
    }

    /** When the alarms of this day ring, in order. Empty if it has none. */
    static List<Long> times(Context c, LocalDate d, ScheduleParser.Kind k) {
        List<Long> out = new ArrayList<>();
        int first = k == ScheduleParser.Kind.OFF ? -1 : Store.time(c, k);
        if (first < 0) return out;
        int step = Store.interval(c);
        int last = step == 0 ? first : Math.min(first + SERIES_MINUTES, 24 * 60 - 1);
        for (int m = first; m <= last; m += Math.max(step, 1)) {
            out.add(ZonedDateTime.of(d, LocalTime.of(m / 60, m % 60),
                    ZoneId.systemDefault()).toInstant().toEpochMilli());
        }
        return out;
    }

    /** How many of today's alarms have not rung yet, ignoring "I'm awake". */
    static int remainingToday(Context c) {
        LocalDate today = LocalDate.now();
        int n = 0;
        for (long at : times(c, today, Store.kind(c, today))) {
            if (at > System.currentTimeMillis()) n++;
        }
        return n;
    }

    /** Turns off the rest of today's alarms, including a pending snooze. */
    static void awake(Context c) {
        Store.prefs(c).edit().putString("awake", LocalDate.now().toString()).apply();
        c.getSystemService(AlarmManager.class).cancel(intent(c, "snooze"));
        reschedule(c);
    }

    static void undoAwake(Context c) {
        Store.prefs(c).edit().remove("awake").apply();
        reschedule(c);
    }
}
