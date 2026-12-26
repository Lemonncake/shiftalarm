package com.example.shiftalarm;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** Plays the alarm until dismissed, snoozed, or ten minutes pass. */
public class AlarmService extends Service {
    static final String STOP = "stop";
    static final String SNOOZE = "snooze";
    static final String AWAKE = "awake";
    private static final long LIMIT = 10 * 60_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaPlayer player;
    private PowerManager.WakeLock lock;
    private boolean ringing;
    private int volumeBefore = -1;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Ui.localize(base));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (STOP.equals(action) || SNOOZE.equals(action) || AWAKE.equals(action)) {
            if (AWAKE.equals(action)) Scheduler.awake(this);
            if (SNOOZE.equals(action)) {
                Scheduler.setAt(this, "snooze", System.currentTimeMillis() + 10 * 60_000L);
            }
            stopSelf();
            return START_NOT_STICKY;
        }

        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel channel = new NotificationChannel(
                "alarm", getString(R.string.channel), NotificationManager.IMPORTANCE_HIGH);
        channel.setSound(null, null); // the service plays the sound itself
        nm.createNotificationChannel(channel);

        PendingIntent screen = PendingIntent.getActivity(this, 0,
                new Intent(this, RingActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "alarm")
                .setSmallIcon(R.drawable.ic_alarm)
                .setContentTitle(getString(R.string.alarm_title))
                .setCategory(Notification.CATEGORY_ALARM)
                .setOngoing(true)
                .setContentIntent(screen)
                .setFullScreenIntent(screen, true)
                .addAction(new Notification.Action.Builder(null, getString(R.string.snooze), action(SNOOZE)).build())
                .addAction(new Notification.Action.Builder(null, getString(R.string.dismiss), action(STOP)).build())
                .addAction(new Notification.Action.Builder(null, getString(R.string.awake_short), action(AWAKE)).build())
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(1, n);
        }

        if (!ringing) ring();
        handler.removeCallbacksAndMessages(null);
        // In a series, fall silent before the next one so each is noticeable.
        int step = Store.interval(this);
        long limit = step == 0 ? LIMIT : Math.min(LIMIT, (step - 1) * 60_000L);
        handler.postDelayed(this::stopSelf, limit);
        return START_NOT_STICKY;
    }

    private PendingIntent action(String name) {
        return PendingIntent.getService(this, 0,
                new Intent(this, AlarmService.class).setAction(name), PendingIntent.FLAG_IMMUTABLE);
    }

    private void ring() {
        ringing = true;
        lock = getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "shiftalarm:ring");
        lock.acquire(LIMIT + 60_000L);
        if (Store.prefs(this).getBoolean("vibrate", true)) {
            getSystemService(Vibrator.class)
                    .vibrate(VibrationEffect.createWaveform(new long[] {0, 800, 600}, 0));
        }
        raiseVolume();
        // The phone's alarm sound can be missing or unreadable (some theme
        // sounds are), so fall back to other sounds and finally a built-in beep.
        Uri beep = Uri.parse("android.resource://" + getPackageName() + "/" + R.raw.beep);
        String mode = Sounds.mode(this);
        if (mode.equals("beep") && play(beep)) return;
        if (mode.equals("file") && play(Uri.fromFile(Sounds.file(this)))) return;
        Uri[] sounds = {
                RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM),
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE),
                beep,
        };
        for (Uri sound : sounds) {
            if (sound != null && play(sound)) break;
        }
    }

    private boolean play(Uri sound) {
        MediaPlayer next = new MediaPlayer();
        try {
            next.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build());
            next.setDataSource(this, sound);
            next.setLooping(true);
            next.prepare();
            next.start();
            player = next;
            return true;
        } catch (Exception e) {
            android.util.Log.w("ShiftAlarm", "Cannot play " + sound, e);
            next.release();
            return false;
        }
    }

    /** Makes sure the alarm volume is at least 70% while ringing. */
    private void raiseVolume() {
        try {
            AudioManager audio = getSystemService(AudioManager.class);
            int now = audio.getStreamVolume(AudioManager.STREAM_ALARM);
            int wanted = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM) * 7 / 10;
            if (now < wanted) {
                audio.setStreamVolume(AudioManager.STREAM_ALARM, wanted, 0);
                volumeBefore = now;
            }
        } catch (SecurityException e) {
            android.util.Log.w("ShiftAlarm", "Cannot change the alarm volume", e);
        }
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (player != null) player.release();
        if (volumeBefore >= 0) {
            getSystemService(AudioManager.class)
                    .setStreamVolume(AudioManager.STREAM_ALARM, volumeBefore, 0);
        }
        getSystemService(Vibrator.class).cancel();
        if (lock != null && lock.isHeld()) lock.release();
        RingActivity.close();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
