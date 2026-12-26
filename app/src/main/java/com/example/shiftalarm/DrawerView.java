package com.example.shiftalarm;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

/** A page with a menu that slides in from the left. */
class DrawerView extends FrameLayout {
    private final View scrim, panel;
    private final int width, slop;
    private float downX, downY;
    private boolean open;

    DrawerView(Context c, View content, View menu) {
        super(c);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        width = Math.min(Ui.dp(c, 320),
                c.getResources().getDisplayMetrics().widthPixels - Ui.dp(c, 48));
        addView(content, new LayoutParams(-1, -1));
        scrim = new View(c);
        scrim.setBackgroundColor(0x99000000);
        scrim.setOnClickListener(v -> close());
        scrim.setVisibility(GONE);
        addView(scrim, new LayoutParams(-1, -1));
        panel = menu;
        panel.setClickable(true); // taps on the menu must not reach the page
        panel.setTranslationX(-width);
        panel.setVisibility(INVISIBLE);
        addView(panel, new LayoutParams(width, -1, Gravity.START));
    }

    boolean isOpen() {
        return open;
    }

    void open() {
        open = true;
        scrim.setVisibility(VISIBLE);
        panel.setVisibility(VISIBLE);
        panel.animate().translationX(0).setDuration(200).withEndAction(null);
    }

    void close() {
        open = false;
        scrim.setVisibility(GONE);
        panel.animate().translationX(-width).setDuration(200).withEndAction(() -> {
            if (!open) panel.setVisibility(INVISIBLE);
        });
    }

    /** Takes over a clearly horizontal swipe; taps and scrolling pass through. */
    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            return false;
        }
        return e.getActionMasked() == MotionEvent.ACTION_MOVE && swiped(e);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP && swiped(e)) {
            if (open) close(); else open();
        }
        return true;
    }

    private boolean swiped(MotionEvent e) {
        float dx = e.getX() - downX, dy = e.getY() - downY;
        return Math.abs(dx) > slop * 3 && Math.abs(dx) > Math.abs(dy) * 2 && (open ? dx < 0 : dx > 0);
    }
}
