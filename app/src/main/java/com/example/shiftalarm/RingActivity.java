package com.example.shiftalarm;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

public class RingActivity extends Activity {
    private static RingActivity current;

    static void close() {
        if (current != null) current.finish();
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Ui.localize(base));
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
        box.setFitsSystemWindows(true);
        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(Ui.dp(this, 24), 0, Ui.dp(this, 24), 0);
        TextClock clock = new TextClock(this);
        clock.setTextSize(72);
        clock.setTextColor(Ui.TEXT);
        clock.setGravity(Gravity.CENTER);
        inner.addView(clock, -1, -2);
        TextView title = Ui.text(this, getString(R.string.alarm_title), 18, Ui.MUTED);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, Ui.dp(this, 32));
        inner.addView(title, -1, -2);
        add(inner, R.string.snooze, AlarmService.SNOOZE, Ui.RAISED, Ui.TEXT);
        add(inner, R.string.dismiss_one, AlarmService.STOP, Ui.RAISED, Ui.TEXT);
        add(inner, R.string.awake_stop, AlarmService.AWAKE, Ui.ACCENT, Ui.ON_ACCENT);
        box.addView(inner, -1, -2);
        setContentView(box);
    }

    private void add(LinearLayout parent, int text, String action, int color, int textColor) {
        TextView b = Ui.button(this, getString(text), color, textColor, () -> {
            startService(new Intent(this, AlarmService.class).setAction(action));
            finish();
        });
        b.setTextSize(20);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, Ui.dp(this, 72));
        p.setMargins(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        parent.addView(b, p);
    }

    @Override
    protected void onDestroy() {
        if (current == this) current = null;
        super.onDestroy();
    }
}
