package com.example.shiftalarm;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Pick a picture, choose the month, tap your row. */
public class ImportActivity extends Activity {
    private YearMonth month;
    private LinearLayout page;
    private TextView title;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LocalDate today = LocalDate.now();
        // Schedules usually arrive late in the month before.
        month = YearMonth.from(today.getDayOfMonth() >= 20 ? today.plusMonths(1) : today);

        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setFitsSystemWindows(true);
        LinearLayout bar = new LinearLayout(this);
        bar.addView(arrow("<", -1), 150, -2);
        title = new TextView(this);
        title.setTextSize(20);
        title.setGravity(Gravity.CENTER);
        bar.addView(title, new LinearLayout.LayoutParams(0, -1, 1));
        bar.addView(arrow(">", 1), 150, -2);
        page.addView(bar);
        TextView hint = new TextView(this);
        hint.setText("Check the month, then tap your name in the LOWER table (the one with "
                + "codes). Drag to move, pinch to zoom.");
        hint.setPadding(24, 8, 24, 16);
        page.addView(hint);
        setContentView(page);
        showMonth();

        if (state == null) {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("image/*"), 1);
        }
    }

    private Button arrow(String text, int step) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(v -> {
            month = month.plusMonths(step);
            showMonth();
        });
        return b;
    }

    private void showMonth() {
        title.setText(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)));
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
        ZoomImageView view = new ZoomImageView(this, image,
                (x, y) -> confirm(image, pixels,
                        ScheduleParser.parseRow(pixels, w, h, y, month.lengthOfMonth())));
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

    /** The cell as it looks in the picture, as base64 PNG. */
    private static String crop(Bitmap image, int[] box) {
        Bitmap cell = Bitmap.createBitmap(image, box[0], box[1], box[2] - box[0], box[3] - box[1]);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        cell.compress(Bitmap.CompressFormat.PNG, 100, out);
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
    }

    private void confirm(Bitmap image, int[] pixels, ScheduleParser.Row row) {
        if (row == null) {
            Toast.makeText(this, "No row with " + month.lengthOfMonth()
                    + " days found there. Check the month and tap your name.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        ScheduleParser.Kind[] kinds = row.kinds;
        String[] codes = new String[kinds.length];
        int withCode = 0;
        for (int i = 0; i < kinds.length; i++) {
            if (ScheduleParser.hasText(pixels, image.getWidth(), row.boxes[i])) {
                codes[i] = crop(image, row.boxes[i]);
                withCode++;
            }
        }
        StringBuilder summary = new StringBuilder("Days with a code: " + withCode + "\n\n");
        for (ScheduleParser.Kind k : ScheduleParser.Kind.values()) {
            StringBuilder days = new StringBuilder();
            for (int i = 0; i < kinds.length; i++) {
                if (kinds[i] == k) days.append(days.length() == 0 ? "" : ", ").append(i + 1);
            }
            if (days.length() > 0) {
                summary.append(Store.label(k)).append(": ").append(days).append("\n\n");
            }
        }
        new AlertDialog.Builder(this)
                .setTitle("Is this your row?")
                .setMessage(summary)
                .setPositiveButton("Save", (dialog, which) -> {
                    Store.saveMonth(this, month, kinds, codes);
                    Scheduler.reschedule(this);
                    finish();
                })
                .setNegativeButton("Try again", null)
                .show();
    }
}
