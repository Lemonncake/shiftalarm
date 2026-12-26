package com.example.shiftalarm;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.widget.TextView;

import java.util.Locale;

/** Language choice and the rounded Material-style building blocks. */
final class Ui {
    static final int BG = 0xFF121316;
    static final int SURFACE = 0xFF1E2025;
    static final int RAISED = 0xFF2B2E35;
    static final int ACCENT = 0xFFA8C7FA;
    static final int ON_ACCENT = 0xFF0A305F;
    static final int TEXT = 0xFFE3E2E6;
    static final int MUTED = 0xFFA9ABB3;
    static final int ERROR = 0xFF5C1F1F;

    /** The context in the language chosen in the app, if one was chosen. */
    static Context localize(Context base) {
        String language = Store.prefs(base).getString("lang", null);
        if (language == null) return base;
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(new Locale(language));
        return base.createConfigurationContext(config);
    }

    /** The locale that matches the strings on screen. */
    static Locale locale(Context c) {
        return new Locale(c.getString(R.string.locale_tag));
    }

    static int dp(Context c, int value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable rounded(Context c, int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radius));
        return d;
    }

    /** A rounded background that ripples when touched. */
    static Drawable touchable(Context c, int color, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF),
                rounded(c, color, radius), rounded(c, 0xFFFFFFFF, radius));
    }

    static TextView text(Context c, CharSequence s, int size, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    static TextView button(Context c, CharSequence s, int color, int textColor, Runnable action) {
        TextView t = text(c, s, 16, textColor);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
        t.setMinHeight(dp(c, 48));
        t.setBackground(touchable(c, color, 24));
        t.setOnClickListener(v -> action.run());
        return t;
    }
}
