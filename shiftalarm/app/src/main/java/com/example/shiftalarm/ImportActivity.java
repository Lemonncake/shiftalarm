package com.example.shiftalarm;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Pick a picture, tap your name, check the month, save. */
public class ImportActivity extends Activity {
    private LinearLayout page;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Ui.localize(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setFitsSystemWindows(true);
        TextView hint = Ui.text(this, getString(R.string.tap_name), 16, Ui.TEXT);
        hint.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        hint.setBackground(Ui.rounded(this, Ui.SURFACE, 16));
        LinearLayout.LayoutParams margins = new LinearLayout.LayoutParams(-1, -2);
        margins.setMargins(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        page.addView(hint, margins);
        setContentView(page);

        if (Intent.ACTION_SEND.equals(getIntent().getAction())) {
            // A picture shared from another app. Only content: addresses are
            // accepted, so no app can point us at our own private files.
            Uri shared = getIntent().getParcelableExtra(Intent.EXTRA_STREAM);
            show(shared != null && "content".equals(shared.getScheme()) ? shared : null);
        } else if (state == null) {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("image/*"), 1);
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null) {
            finish();
            return;
        }
        show(data.getData());
    }

    private void show(Uri uri) {
        Bitmap image = uri == null ? null : load(uri);
        if (image == null) {
            Toast.makeText(this, R.string.open_failed, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        int w = image.getWidth(), h = image.getHeight();
        int[] pixels = new int[w * h];
        image.getPixels(pixels, 0, w, 0, 0, w, h);
        ScheduleParser parser = new ScheduleParser(pixels, w, h);
        ZoomImageView view = new ZoomImageView(this, image, (x, y) -> read(parser, pixels, w, y));
        page.addView(view, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private Bitmap load(Uri uri) {
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, options);
            }
            options.inSampleSize = 1;
            while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 4000) {
                options.inSampleSize *= 2;
            }
            options.inJustDecodeBounds = false;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                return BitmapFactory.decodeStream(in, null, options);
            }
        } catch (Exception e) {
            return null;
        }
    }

    private void read(ScheduleParser parser, int[] pixels, int w, int y) {
        ScheduleParser.Row tapped = parser.row(y);
        if (tapped == null) {
            Toast.makeText(this, R.string.no_row, Toast.LENGTH_LONG).show();
            return;
        }
        ScheduleParser.Row row = parser.person(tapped);
        Recognizer recognizer = Store.recognizer(this);
        String[] codes = new String[row.kinds.length];
        String[] shapes = new String[row.kinds.length];
        for (int i = 0; i < codes.length; i++) {
            // The Д/Н schedule has no duty codes.
            if (row.type != null || row.kinds[i] == ScheduleParser.Kind.OFF) continue;
            Recognizer.Glyph glyph = Recognizer.glyph(pixels, w, row.boxes[i]);
            if (glyph == null) continue;
            codes[i] = recognizer.read(glyph);
            shapes[i] = glyph.encode();
        }
        YearMonth month = ScheduleParser.detectMonth(row.greyDays, YearMonth.now());
        confirm(row.kinds, codes, shapes, month == null ? YearMonth.now() : month, month != null);
    }

    private String name(YearMonth m) {
        return m.format(DateTimeFormatter.ofPattern("LLLL yyyy", Ui.locale(this)));
    }

    private void confirm(ScheduleParser.Kind[] kinds, String[] codes, String[] shapes,
                         YearMonth month, boolean detected) {
        StringBuilder summary = new StringBuilder();
        if (!detected) summary.append(getString(R.string.month_unknown)).append("\n\n");
        if (month.lengthOfMonth() != kinds.length) {
            summary.append(getString(R.string.month_length, kinds.length, name(month),
                    month.lengthOfMonth())).append("\n\n");
        }
        for (int i = 0; i < kinds.length; i++) {
            if (kinds[i] == ScheduleParser.Kind.OFF) continue;
            summary.append(i + 1).append("  ").append(Store.label(this, kinds[i]));
            if (codes[i] != null) summary.append("  ").append(codes[i]);
            summary.append('\n');
        }
        if (java.util.Arrays.asList(codes).contains("?")) {
            summary.append('\n').append(getString(R.string.unread_hint));
        }
        new AlertDialog.Builder(this)
                .setTitle(name(month))
                .setMessage(summary)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    Store.saveMonth(this, month, kinds, codes, shapes);
                    Scheduler.reschedule(this);
                    if (Intent.ACTION_SEND.equals(getIntent().getAction())) {
                        startActivity(new Intent(this, MainActivity.class)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                        | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                .putExtra("month", month.toString()));
                    } else {
                        setResult(RESULT_OK, new Intent().putExtra("month", month.toString()));
                    }
                    finish();
                })
                .setNeutralButton(R.string.change_month,
                        (dialog, which) -> chooseMonth(kinds, codes, shapes, month))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void chooseMonth(ScheduleParser.Kind[] kinds, String[] codes, String[] shapes,
                             YearMonth current) {
        YearMonth[] months = new YearMonth[13];
        String[] names = new String[months.length];
        for (int i = 0; i < months.length; i++) {
            months[i] = YearMonth.now().plusMonths(i - 6);
            names[i] = name(months[i]);
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.month_title)
                .setItems(names, (dialog, i) -> confirm(kinds, codes, shapes, months[i], true))
                .setOnCancelListener(d -> confirm(kinds, codes, shapes, current, true))
                .show();
    }
}
