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
import java.util.HashSet;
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

    /** Cancels every day alarm and sets them again from the stored shifts. */
    static void reschedule(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        for (String id : Store.prefs(c).getStringSet("scheduled", new HashSet<>())) {
            am.cancel(intent(c, id));
        }
        Set<String> ids = new HashSet<>();
        if (canSchedule(c)) {
            long now = System.currentTimeMillis();
            for (Map.Entry<LocalDate, ScheduleParser.Kind> e : Store.days(c).entrySet()) {
                long at = millis(c, e.getKey(), e.getValue());
                if (at <= now) continue;
                String id = "day/" + e.getKey();
                setAt(c, id, at);
                ids.add(id);
            }
        }
        Store.prefs(c).edit().putStringSet("scheduled", ids).apply();
    }

    /** When the alarm for this day rings, or -1 if it has none. */
    static long millis(Context c, LocalDate d, ScheduleParser.Kind k) {
        int minutes = k == ScheduleParser.Kind.OFF ? -1 : Store.time(c, k);
        if (minutes < 0) return -1;
        return ZonedDateTime.of(d, LocalTime.of(minutes / 60, minutes % 60),
                ZoneId.systemDefault()).toInstant().toEpochMilli();
    }
}
