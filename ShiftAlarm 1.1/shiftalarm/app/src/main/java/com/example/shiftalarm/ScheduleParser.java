package com.example.shiftalarm;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads one employee row from a screenshot of a shift table.
 * Plain Java (no Android classes) so it can be tested on a desktop JVM.
 * Expects a straight, uncropped-row screenshot with dark grid lines.
 */
public final class ScheduleParser {
    public enum Kind { OFF, GREEN, ORANGE, BLUE, PURPLE, RED }

    private static final int DARK = 110;
    /** Looser limit for grid lines that resizing has blurred to grey. */
    private static final int FAINT = 150;

    private static boolean dark(int c) {
        return dark(c, DARK);
    }

    private static boolean dark(int c, int limit) {
        return Math.max((c >> 16) & 255, Math.max((c >> 8) & 255, c & 255)) < limit;
    }

    /** Merges adjacent indices (thick lines) into their centre. */
    private static List<Integer> merge(List<Integer> in) {
        List<Integer> out = new ArrayList<>();
        int i = 0;
        while (i < in.size()) {
            int j = i;
            while (j + 1 < in.size() && in.get(j + 1) - in.get(j) <= 1) j++;
            out.add((in.get(i) + in.get(j)) / 2);
            i = j + 1;
        }
        return out;
    }

    /** One employee row: the colour and pixel box (x0, y0, x1, y1) of every day cell. */
    public static final class Row {
        public final Kind[] kinds;
        public final int[][] boxes;

        Row(Kind[] kinds, int[][] boxes) {
            this.kinds = kinds;
            this.boxes = boxes;
        }
    }

    /**
     * @param px     ARGB pixels, row by row
     * @param tapY   y coordinate (image pixels) inside the wanted row
     * @param days   number of days in the month the table shows
     * @return the row, or null if the row or its day cells were not found
     */
    public static Row parseRow(int[] px, int w, int h, int tapY, int days) {
        Row out = parseRow(px, w, h, tapY, days, DARK);
        return out != null ? out : parseRow(px, w, h, tapY, days, FAINT);
    }

    private static Row parseRow(int[] px, int w, int h, int tapY, int days, int limit) {
        List<Integer> hl = new ArrayList<>();
        for (int y = 0; y < h; y++) {
            int n = 0;
            for (int x = 0; x < w; x++) if (dark(px[y * w + x], limit)) n++;
            if (n > w * 0.4) hl.add(y);
        }
        hl = merge(hl);
        int top = -1, bottom = -1;
        for (int i = 0; i + 1 < hl.size(); i++) {
            if (hl.get(i) < tapY && tapY < hl.get(i + 1)) {
                top = hl.get(i);
                bottom = hl.get(i + 1);
            }
        }
        if (top < 0 || bottom - top < 6) return null;

        // Borders between filled cells can be too faint to see, so take the column
        // positions from this row or the nearest clean row above it (the header).
        int height = bottom - top;
        for (int i = hl.indexOf(top); i >= 0; i--) {
            int a = hl.get(i), b = hl.get(i + 1);
            if (b - a > height * 1.5) break; // gap between two tables
            int[] edges = dayEdges(px, w, a, b, days, limit);
            if (edges == null) continue;
            Kind[] kinds = new Kind[days];
            int[][] boxes = new int[days][];
            for (int d = 0; d < days; d++) {
                kinds[d] = classify(px, w, edges[d], edges[d + 1], top, bottom);
                boxes[d] = new int[] {edges[d] + 1, top + 1, edges[d + 1], bottom};
            }
            return new Row(kinds, boxes);
        }
        return null;
    }

    /** The days+1 x positions bounding the day cells in the band top..bottom, or null. */
    private static int[] dayEdges(int[] px, int w, int top, int bottom, int days, int limit) {
        List<Integer> vl = new ArrayList<>();
        for (int x = 0; x < w; x++) {
            int n = 0;
            for (int y = top + 1; y < bottom; y++) if (dark(px[y * w + x], limit)) n++;
            if (n >= (bottom - top - 1) * 0.9) vl.add(x);
        }
        vl = merge(vl);

        // Day columns are the run of equally wide cells. One extra is allowed
        // for a bordered "total" column after the last day.
        int start = 0;
        while (start + 1 < vl.size()) {
            double sum = vl.get(start + 1) - vl.get(start);
            int count = 1;
            while (start + count + 1 < vl.size()) {
                int width = vl.get(start + count + 1) - vl.get(start + count);
                double mean = sum / count;
                if (Math.abs(width - mean) > mean * 0.25) break;
                sum += width;
                count++;
            }
            if (count == days || count == days + 1) {
                int[] edges = new int[days + 1];
                for (int d = 0; d <= days; d++) edges[d] = vl.get(start + d);
                return edges;
            }
            start += count;
        }
        return null;
    }

    /** True if there is writing inside the cell: pixels clearly darker than its fill. */
    public static boolean hasText(int[] px, int w, int[] box) {
        int fill = 0;
        for (int y = box[1] + 1; y < box[3] - 1; y++) {
            for (int x = box[0] + 1; x < box[2] - 1; x++) {
                fill = Math.max(fill, brightness(px[y * w + x]));
            }
        }
        int n = 0;
        for (int y = box[1] + 1; y < box[3] - 1; y++) {
            for (int x = box[0] + 1; x < box[2] - 1; x++) {
                if (brightness(px[y * w + x]) < fill * 0.72) n++;
            }
        }
        return n >= 4;
    }

    private static int brightness(int c) {
        return (((c >> 16) & 255) * 3 + ((c >> 8) & 255) * 6 + (c & 255)) / 10;
    }

    /** Colour of a cell: the most common colour inside it, ignoring text and borders. */
    private static Kind classify(int[] px, int w, int x0, int x1, int y0, int y1) {
        int[] votes = new int[Kind.values().length];
        for (int y = y0 + 2; y < y1 - 1; y++) {
            for (int x = x0 + 2; x < x1 - 1; x++) {
                int c = px[y * w + x];
                if (!dark(c)) votes[kindOf(c).ordinal()]++;
            }
        }
        int best = 0;
        for (int i = 1; i < votes.length; i++) if (votes[i] > votes[best]) best = i;
        return Kind.values()[best];
    }

    static Kind kindOf(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        if (max == 0 || (max - min) / (double) max < 0.2) return Kind.OFF; // white or grey
        double d = max - min, hue;
        if (max == r) hue = 60 * (((g - b) / d + 6) % 6);
        else if (max == g) hue = 60 * ((b - r) / d + 2);
        else hue = 60 * ((r - g) / d + 4);
        if (hue < 18 || hue >= 340) return Kind.RED;
        if (hue < 65) return Kind.ORANGE;
        if (hue < 170) return Kind.GREEN;
        if (hue < 250) return Kind.BLUE;
        return Kind.PURPLE;
    }
}
