package com.example.shiftalarm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        c.startForegroundService(new Intent(c, AlarmService.class));
        Scheduler.reschedule(c); // tops up the pending alarms
    }
}
