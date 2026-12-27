package com.example.shiftalarm;

import android.content.Context;
import android.media.MediaPlayer;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * The chosen alarm sound. It is copied into the app, so it stays playable when
 * the original is protected, moved, or the phone is still locked after a reboot.
 */
final class Sounds {
    private static final long MAX_BYTES = 30L * 1024 * 1024;

    static File file(Context c) {
        return new File(c.createDeviceProtectedStorageContext().getFilesDir(), "alarm_sound");
    }

    /** "default", "beep" or "file". */
    static String mode(Context c) {
        return Store.prefs(c).getString("sound", "default");
    }

    static void use(Context c, String mode, String name) {
        Store.prefs(c).edit().putString("sound", mode).putString("soundName", name).apply();
    }

    static String label(Context c) {
        switch (mode(c)) {
            case "beep": return c.getString(R.string.sound_beep);
            case "file": return Store.prefs(c).getString("soundName",
                    c.getString(R.string.sound_custom));
            default: return c.getString(R.string.sound_default);
        }
    }

    /** Copies the sound and checks that it plays. False if it cannot be used. */
    static boolean save(Context c, Uri source, String name) {
        File temp = new File(file(c).getPath() + ".tmp");
        MediaPlayer check = new MediaPlayer();
        try {
            try (InputStream in = c.getContentResolver().openInputStream(source);
                 OutputStream out = new FileOutputStream(temp)) {
                byte[] buffer = new byte[65536];
                long total = 0;
                int n;
                while ((n = in.read(buffer)) > 0) {
                    total += n;
                    if (total > MAX_BYTES) throw new IOException("sound too large");
                    out.write(buffer, 0, n);
                }
            }
            check.setDataSource(temp.getPath());
            check.prepare();
            if (!temp.renameTo(file(c))) return false;
            use(c, "file", name);
            return true;
        } catch (Exception e) {
            android.util.Log.w("ShiftAlarm", "Cannot use sound " + source, e);
            return false;
        } finally {
            check.release();
            temp.delete();
        }
    }
}
