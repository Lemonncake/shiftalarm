package com.example.shiftalarm;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextClock;

public class RingActivity extends Activity {
    private static RingActivity current;

    static void close() {
        if (current != null) current.finish();
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        current = this;
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(48, 48, 48, 48);
        TextClock clock = new TextClock(this);
        clock.setTextSize(64);
        clock.setGravity(Gravity.CENTER);
        box.addView(clock, -1, -2);
        box.addView(button("Snooze 10 min", AlarmService.SNOOZE), -1, 220);
        box.addView(button("Dismiss this one", AlarmService.STOP), -1, 220);
        box.addView(button("I'm awake: stop for today", AlarmService.AWAKE), -1, 220);
        setContentView(box);
    }

    private Button button(String text, String action) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(22);
        b.setOnClickListener(v -> {
            startService(new Intent(this, AlarmService.class).setAction(action));
            finish();
        });
        return b;
    }

    @Override
    protected void onDestroy() {
        if (current == this) current = null;
        super.onDestroy();
    }
}
