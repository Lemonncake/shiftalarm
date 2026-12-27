package com.example.shiftalarm;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads the duty code in a cell by comparing its shape with known words.
 * Much more reliable at this tiny size than general text recognition.
 */
public final class Recognizer {
    public static final String[] CODES = {"Почта", "Д", "П", "зв", "CW", "ЕРП Телега", "Неот", "Окна", "зв/П"};
    static final int COLS = 32, ROWS = 12;

    /** The shape of a word: its ink stretched to a fixed grid, and its proportions. */
    public static final class Glyph {
        final double aspect;
        final float[] grid;

        Glyph(double aspect, float[] grid) {
            this.aspect = aspect;
            this.grid = grid;
        }

        /** For storing: "aspect:hex". */
        public String encode() {
            StringBuilder s = new StringBuilder().append(aspect).append(':');
            for (float v : grid) {
                int b = Math.round(v * 255);
                s.append(Character.forDigit(b >> 4, 16)).append(Character.forDigit(b & 15, 16));
            }
            return s.toString();
        }

        public static Glyph decode(String text) {
            int colon = text.indexOf(':');
            float[] grid = new float[COLS * ROWS];
            for (int i = 0; i < grid.length; i++) {
                grid[i] = Integer.parseInt(text.substring(colon + 1 + i * 2, colon + 3 + i * 2), 16) / 255f;
            }
            return new Glyph(Double.parseDouble(text.substring(0, colon)), grid);
        }
    }

    private final List<String> labels = new ArrayList<>();
    private final List<Glyph> glyphs = new ArrayList<>();

    public void add(String label, Glyph g) {
        labels.add(label);
        glyphs.add(g);
    }

    /** The best matching word, or "?" if nothing is close. */
    public String read(Glyph g) {
        String best = "?";
        double bestScore = 0.35;
        for (int i = 0; i < glyphs.size(); i++) {
            Glyph t = glyphs.get(i);
            double score = correlation(g.grid, t.grid)
                    - 0.5 * Math.abs(Math.log(g.aspect / t.aspect));
            if (score >= bestScore) { // later (learned) shapes win ties
                bestScore = score;
                best = labels.get(i);
            }
        }
        return best;
    }

    private static double correlation(float[] a, float[] b) {
        double ma = 0, mb = 0;
        for (int i = 0; i < a.length; i++) {
            ma += a[i];
            mb += b[i];
        }
        ma /= a.length;
        mb /= b.length;
        double ab = 0, aa = 0, bb = 0;
        for (int i = 0; i < a.length; i++) {
            ab += (a[i] - ma) * (b[i] - mb);
            aa += (a[i] - ma) * (a[i] - ma);
            bb += (b[i] - mb) * (b[i] - mb);
        }
        return aa == 0 || bb == 0 ? 0 : ab / Math.sqrt(aa * bb);
    }

    /** How much darker than the cell's fill each pixel is, from 0 to 1. */
    static float[][] ink(int[] px, int w, int[] box) {
        // Step in from the borders, further when the picture is large.
        int inset = Math.max(1, (box[3] - box[1]) / 10);
        int x0 = box[0] + inset, y0 = box[1] + inset;
        int width = Math.max(0, box[2] - inset - x0), height = Math.max(0, box[3] - inset - y0);
        int fill = 1;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                fill = Math.max(fill, brightness(px[(y0 + y) * w + x0 + x]));
            }
        }
        float[][] out = new float[height][width];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                float v = 1 - brightness(px[(y0 + y) * w + x0 + x]) / (float) fill;
                out[y][x] = v < 0.14f ? 0 : v;
            }
        }
        return out;
    }

    private static int brightness(int c) {
        return (((c >> 16) & 255) * 3 + ((c >> 8) & 255) * 6 + (c & 255)) / 10;
    }

    /** The shape of the writing in a cell, or null if the cell is empty. */
    public static Glyph glyph(int[] px, int w, int[] box) {
        float[][] ink = ink(px, w, box);
        int left = Integer.MAX_VALUE, right = -1, top = Integer.MAX_VALUE, bottom = -1, n = 0;
        float peak = 0;
        for (float[] line : ink) for (float v : line) peak = Math.max(peak, v);
        if (peak < 0.28f) return null;
        for (int y = 0; y < ink.length; y++) {
            for (int x = 0; x < ink[y].length; x++) {
                if (ink[y][x] < peak * 0.4f) continue;
                n++;
                left = Math.min(left, x);
                right = Math.max(right, x);
                top = Math.min(top, y);
                bottom = Math.max(bottom, y);
            }
        }
        if (n < 4) return null;
        int width = right - left + 1, height = bottom - top + 1;
        float[] grid = new float[COLS * ROWS];
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                // average over 4x4 sample points of the source area
                float sum = 0;
                for (int i = 0; i < 4; i++) {
                    for (int j = 0; j < 4; j++) {
                        int y = top + (int) ((r + (i + 0.5) / 4) * height / ROWS);
                        int x = left + (int) ((c + (j + 0.5) / 4) * width / COLS);
                        sum += ink[y][x];
                    }
                }
                grid[r * COLS + c] = Math.min(1, sum / 16 / peak);
            }
        }
        return new Glyph(width / (double) height, grid);
    }
}
