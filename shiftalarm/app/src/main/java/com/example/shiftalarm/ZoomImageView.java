package com.example.shiftalarm;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/** Picture that can be dragged and pinched; reports taps in image pixels. */
class ZoomImageView extends View {
    interface OnTap { void tap(int x, int y); }

    private final Bitmap image;
    private final GestureDetector gestures;
    private final ScaleGestureDetector pinch;
    private float scale, dx, dy;

    ZoomImageView(Context c, Bitmap image, OnTap onTap) {
        super(c);
        this.image = image;
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) {
                return true;
            }
            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float x, float y) {
                dx -= x;
                dy -= y;
                invalidate();
                return true;
            }
            @Override public boolean onSingleTapUp(MotionEvent e) {
                int x = (int) ((e.getX() - dx) / scale), y = (int) ((e.getY() - dy) / scale);
                if (x >= 0 && y >= 0 && x < image.getWidth() && y < image.getHeight()) {
                    onTap.tap(x, y);
                }
                return true;
            }
        });
        pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                float next = Math.max(0.2f, Math.min(12f, scale * d.getScaleFactor()));
                float factor = next / scale;
                dx = d.getFocusX() - (d.getFocusX() - dx) * factor;
                dy = d.getFocusY() - (d.getFocusY() - dy) * factor;
                scale = next;
                invalidate();
                return true;
            }
        });
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        pinch.onTouchEvent(e);
        if (!pinch.isInProgress()) gestures.onTouchEvent(e);
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        // Start zoomed in on the names, so that rows are big enough to tap.
        if (scale == 0) scale = getWidth() * 2.5f / image.getWidth();
        canvas.translate(dx, dy);
        canvas.scale(scale, scale);
        canvas.drawBitmap(image, 0, 0, new Paint(Paint.FILTER_BITMAP_FLAG));
    }
}
