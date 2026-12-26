package com.example.shiftalarm;

import android.app.Activity;
import android.app.AlertDialog;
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
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setFitsSystemWindows(true);
        TextView hint = new TextView(this);
        hint.setText("Tap your name. Drag to move, pinch to zoom.");
        hint.setTextSize(16);
        hint.setPadding(24, 16, 24, 16);
        page.addView(hint);
        setContentView(page);

        if (state == null) {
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
        Bitmap image = load(data.getData());
        if (image == null) {
            Toast.makeText(this, "Could not open that picture", Toast.LENGTH_LONG).show();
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
            Toast.makeText(this, "No schedule row found there. Tap your name.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        ScheduleParser.Row row = parser.lowest(tapped);
        Recognizer recognizer = Store.recognizer(this);
        String[] codes = new String[row.kinds.length];
        String[] shapes = new String[row.kinds.length];
        for (int i = 0; i < codes.length; i++) {
            if (row.kinds[i] == ScheduleParser.Kind.OFF) continue;
            Recognizer.Glyph glyph = Recognizer.glyph(pixels, w, row.boxes[i]);
            if (glyph == null) continue;
            codes[i] = recognizer.read(glyph);
            shapes[i] = glyph.encode();
        }
        YearMonth month = ScheduleParser.detectMonth(row.greyDays, YearMonth.now());
        confirm(row.kinds, codes, shapes, month == null ? YearMonth.now() : month, month != null);
    }

    private static String name(YearMonth m) {
        return m.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US));
    }

    private void confirm(ScheduleParser.Kind[] kinds, String[] codes, String[] shapes,
                         YearMonth month, boolean detected) {
        StringBuilder summary = new StringBuilder();
        if (!detected) summary.append("The month was not recognised. Please check it.\n\n");
        if (month.lengthOfMonth() != kinds.length) {
            summary.append("The picture has ").append(kinds.length).append(" days, but ")
                    .append(name(month)).append(" has ").append(month.lengthOfMonth())
                    .append(".\n\n");
        }
        for (int i = 0; i < kinds.length; i++) {
            if (kinds[i] == ScheduleParser.Kind.OFF) continue;
            summary.append(i + 1).append("  ").append(Store.label(kinds[i]));
            if (codes[i] != null) summary.append("  ").append(codes[i]);
            summary.append('\n');
        }
        summary.append("\nA \"?\" is a code that could not be read. After saving, tap that day "
                + "to set it.");
        new AlertDialog.Builder(this)
                .setTitle(name(month))
                .setMessage(summary)
                .setPositiveButton("Save", (dialog, which) -> {
                    Store.saveMonth(this, month, kinds, codes, shapes);
                    Scheduler.reschedule(this);
                    setResult(RESULT_OK, new Intent().putExtra("month", month.toString()));
                    finish();
                })
                .setNeutralButton("Change month",
                        (dialog, which) -> chooseMonth(kinds, codes, shapes, month))
                .setNegativeButton("Cancel", null)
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
                .setTitle("Month of this schedule")
                .setItems(names, (dialog, i) -> confirm(kinds, codes, shapes, months[i], true))
                .setOnCancelListener(d -> confirm(kinds, codes, shapes, current, true))
                .show();
    }
}
