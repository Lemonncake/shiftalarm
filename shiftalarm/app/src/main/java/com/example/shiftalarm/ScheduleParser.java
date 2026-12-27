package com.example.shiftalarm;

import java.time.DayOfWeek;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads employee rows from a screenshot of shift tables.
 * Plain Java (no Android classes) so it can be tested on a desktop JVM.
 */
public final class ScheduleParser {
    /** Purple, red and yellow cells are leave and count as OFF. */
    public enum Kind { OFF, GREEN, ORANGE, BLUE, DAY, NIGHT }

    /** One employee row. Boxes are x0, y0, x1, y1 with the far edge excluded. */
    public static final class Row {
        public final Kind[] kinds;
        public final int[][] boxes;
        /** Which header cells are shaded grey (weekends and holidays). */
        public final boolean[] greyDays;
        final int[] name;
        /**
         * DAY or NIGHT for the department whose rows are marked Д or Н,
         * null for the coloured schedule.
         */
        public Kind type;
        int top, bottom;

        Row(Kind[] kinds, int[][] boxes, boolean[] greyDays, int[] name) {
            this.kinds = kinds;
            this.boxes = boxes;
            this.greyDays = greyDays;
            this.name = name;
        }
    }

    private static final int DARK = 110;
    /** Looser limit for grid lines that resizing has blurred to grey. */
    private static final int FAINT = 150;
    /** For the thinnest lines of the Д/Н table in a shrunken copy. */
    private static final int FAINTEST = 175;

    private final int[] px;
    private final int w, h;
    private final List<Integer> strongLines, faintLines, faintestLines;

    public ScheduleParser(int[] px, int w, int h) {
        this.px = px;
        this.w = w;
        this.h = h;
        strongLines = horizontalLines(DARK);
        faintLines = horizontalLines(FAINT);
        faintestLines = horizontalLines(FAINTEST);
    }

    /** The row containing this y coordinate, or null. */
    public Row row(int tapY) {
        // The Д/Н table has thin lines between a person's two rows. Resizing
        // fades them, and a missed one joins the rows, so look for faint ones first.
        Row typed = row(tapY, faintLines, FAINT);
        Row fainter = row(tapY, faintestLines, FAINTEST);
        if (fainter != null && fainter.type != null && (typed == null || typed.type == null
                || fainter.kinds.length > typed.kinds.length)) {
            return fainter;
        }
        if (typed != null && typed.type != null) return typed;
        Row out = row(tapY, strongLines, DARK);
        if (out != null && shaded(out)) return out;
        // A missed line can hide the header: try again with fainter lines.
        Row faint = row(tapY, faintLines, FAINT);
        if (out == null) return faint;
        if (faint == null || !shaded(faint) || faint.greyDays.length != out.greyDays.length) return out;
        Row mixed = new Row(out.kinds, out.boxes, faint.greyDays, out.name);
        mixed.type = out.type;
        mixed.top = out.top;
        mixed.bottom = out.bottom;
        return mixed;
    }

    private static boolean shaded(Row r) {
        for (boolean grey : r.greyDays) if (grey) return true;
        return false;
    }

    /**
     * The lowest row in the picture with the same name as this one. The lower
     * tables carry the duty codes, so this lets the user tap either table.
     */
    public Row lowest(Row tapped) {
        if (tapped.name == null) return tapped;
        for (int i = strongLines.size() - 2; i >= 0; i--) {
            int middle = (strongLines.get(i) + strongLines.get(i + 1)) / 2;
            if (middle <= tapped.name[3]) break;
            Row r = row(middle);
            if (r != null && r.name != null && sameText(tapped.name, r.name)) return r;
        }
        return tapped;
    }

    /**
     * All the shifts of the person in the tapped row. The Д/Н schedule gives
     * each person a night row with a day row under it; the coloured one
     * repeats the name in a lower table.
     */
    public Row person(Row tapped) {
        if (tapped.type == null) return lowest(tapped);
        int half = (tapped.bottom - tapped.top) / 2;
        boolean night = tapped.type == Kind.NIGHT;
        Row other = row(night ? tapped.bottom + half : tapped.top - half);
        if (other == null || other.type != (night ? Kind.DAY : Kind.NIGHT)
                || other.kinds.length != tapped.kinds.length) {
            return tapped;
        }
        Kind[] both = tapped.kinds.clone();
        for (int i = 0; i < both.length; i++) {
            if (both[i] == Kind.OFF || other.kinds[i] == Kind.DAY) {
                if (other.kinds[i] != Kind.OFF) both[i] = other.kinds[i];
            }
        }
        Row merged = new Row(both, tapped.boxes, tapped.greyDays, tapped.name);
        merged.type = tapped.type;
        return merged;
    }

    /** The month near now whose weekends best match the grey days, or null. */
    public static YearMonth detectMonth(boolean[] grey, YearMonth now) {
        YearMonth best = null;
        int bestScore = Integer.MAX_VALUE;
        // Nearest to next month first, so it wins ties.
        for (int offset : new int[] {1, 0, 2, -1, 3, -2, -3, -4, -5, -6}) {
            YearMonth m = now.plusMonths(offset);
            if (m.lengthOfMonth() != grey.length) continue;
            int wrong = 0;
            for (int d = 0; d < grey.length; d++) {
                DayOfWeek day = m.atDay(d + 1).getDayOfWeek();
                boolean weekend = day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
                if (weekend != grey[d]) wrong++;
            }
            if (wrong < bestScore) {
                bestScore = wrong;
                best = m;
            }
        }
        return bestScore <= 7 ? best : null; // holidays add a few grey days
    }

    private Row row(int tapY, List<Integer> hl, int limit) {
        int at = -1;
        for (int i = 0; i + 1 < hl.size(); i++) {
            if (hl.get(i) < tapY && tapY < hl.get(i + 1)) at = i;
        }
        if (at < 0) return null;
        int top = hl.get(at), bottom = hl.get(at + 1), height = bottom - top;
        if (height < 6) return null;

        // Borders between filled cells can be too faint to see, so take the column
        // positions from this row or a clean row above it. The highest
        // such row of the table is its header.
        int[] edges = null;
        List<int[]> bands = new ArrayList<>();
        int headerTop = top, headerBottom = bottom;
        for (int i = at; i >= 0; i--) {
            int a = hl.get(i), b = hl.get(i + 1);
            if (b - a > height * 1.5) break; // gap between two tables
            int[] found = dayEdges(a, b, limit);
            if (found == null) continue;
            bands.add(new int[] {a, b});
            // A row with a faint border gives a shorter run, so keep the longest.
            if (edges == null || found.length > edges.length) edges = found;
            headerTop = a;
            headerBottom = b;
        }
        if (edges == null) return null;

        int days = edges.length - 2; // edges[0] is the line left of the name cell
        Kind[] kinds = new Kind[days];
        int[][] boxes = new int[days][];
        boolean[] grey = new boolean[days];
        Kind type = rowType(edges, top, bottom);
        for (int d = 0; d < days; d++) {
            boxes[d] = new int[] {edges[d + 1] + 1, top + 1, edges[d + 2], bottom};
            if (type != null) {
                // Weekends are tinted in every row, so count the tinted rows.
                kinds[d] = marked(boxes[d]) ? type : Kind.OFF;
                int tinted = 0;
                for (int[] band : bands) {
                    if (isTinted(new int[] {edges[d + 1] + 1, band[0] + 1, edges[d + 2], band[1]})) {
                        tinted++;
                    }
                }
                grey[d] = tinted >= 2;
                continue;
            }
            kinds[d] = classify(boxes[d]);
            grey[d] = isGrey(new int[] {edges[d + 1] + 1, headerTop + 1, edges[d + 2], headerBottom});
        }
        int[] name = edges[0] < 0 ? null : new int[] {edges[0] + 1, top + 1, edges[1], bottom};
        Row out = new Row(kinds, boxes, grey, name);
        out.type = type;
        out.top = top;
        out.bottom = bottom;
        return out;
    }

    /**
     * DAY or NIGHT if the cell before the first day is a narrow one holding the
     * single letter Д or Н, else null.
     */
    private Kind rowType(int[] edges, int top, int bottom) {
        if (edges[0] < 0) return null;
        int days = edges.length - 2;
        double cell = (edges[days + 1] - edges[1]) / (double) days;
        if (edges[1] - edges[0] > cell * 2.5) return null; // a name, not a letter
        Recognizer.Glyph g = Recognizer.glyph(px, w, new int[] {edges[0] + 1, top + 1, edges[1], bottom});
        if (g == null || g.aspect < 0.5 || g.aspect > 1.6) return null;
        // Н has a bar across the middle, Д only one near its foot.
        if (bar(g, 3, 8) > 0.5) return Kind.NIGHT;
        return bar(g, 7, Recognizer.ROWS) > 0.45 ? Kind.DAY : null;
    }

    /** The strongest horizontal stroke across the middle of rows from..to. */
    private static double bar(Recognizer.Glyph g, int from, int to) {
        double best = 0;
        for (int r = from; r < to; r++) {
            double sum = 0;
            for (int c = 11; c < 21; c++) sum += g.grid[r * Recognizer.COLS + c];
            best = Math.max(best, sum / 10);
        }
        return best;
    }

    /** True if the cell holds writing that is not red (red letters are leave). */
    private boolean marked(int[] box) {
        float[][] ink = Recognizer.ink(px, w, box);
        int inset = Math.max(1, (box[3] - box[1]) / 10);
        int dark = 0, red = 0;
        for (int y = 0; y < ink.length; y++) {
            for (int x = 0; x < ink[y].length; x++) {
                if (ink[y][x] < 0.3f) continue;
                int c = px[(box[1] + inset + y) * w + box[0] + inset + x];
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                dark++;
                int other = Math.max(g, b);
                if (r - other > 18 && r > other * 1.15) red++; // small red text looks brownish
            }
        }
        return dark >= 4 && red * 2 < dark;
    }

    /** A pale colour fill, as used for weekends in the Д/Н schedule. */
    private boolean isTinted(int[] box) {
        int tinted = 0, all = 0;
        for (int y = box[1] + 1; y < box[3] - 1; y++) {
            for (int x = box[0] + 1; x < box[2] - 1; x++) {
                int c = px[y * w + x];
                int max = brightest(c);
                if (max < DARK) continue;
                int min = Math.min((c >> 16) & 255, Math.min((c >> 8) & 255, c & 255));
                all++;
                if (max >= 215 && max - min >= 12 && max - min <= 70) tinted++;
            }
        }
        return tinted > all / 2;
    }

    /**
     * For the band top..bottom: the x of the line before the first day cell
     * (or -1), followed by the days+1 lines bounding the day cells. Null if
     * there is no run of 28 to 32 equally wide cells.
     */
    private int[] dayEdges(int top, int bottom, int limit) {
        List<Integer> vl = new ArrayList<>();
        for (int x = 0; x < w; x++) {
            int n = 0;
            for (int y = top + 1; y < bottom; y++) if (brightest(px[y * w + x]) < limit) n++;
            if (n >= (bottom - top - 1) * 0.9) vl.add(x);
        }
        vl = merge(vl);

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
            if (count >= 28 && count <= 32) {
                int days = Math.min(count, 31); // a 32nd cell is a total column
                int[] edges = new int[days + 2];
                edges[0] = start > 0 ? vl.get(start - 1) : -1;
                for (int d = 0; d <= days; d++) edges[d + 1] = vl.get(start + d);
                return edges;
            }
            start += count;
        }
        return null;
    }

    private List<Integer> horizontalLines(int limit) {
        List<Integer> lines = new ArrayList<>();
        for (int y = 0; y < h; y++) {
            int n = 0;
            for (int x = 0; x < w; x++) if (brightest(px[y * w + x]) < limit) n++;
            if (n > w * 0.4) lines.add(y);
        }
        return merge(lines);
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

    private static int brightest(int c) {
        return Math.max((c >> 16) & 255, Math.max((c >> 8) & 255, c & 255));
    }

    /** Colour of a cell: the most common colour inside it, ignoring text and borders. */
    private Kind classify(int[] box) {
        int[] votes = new int[Kind.values().length];
        for (int y = box[1] + 1; y < box[3] - 1; y++) {
            for (int x = box[0] + 1; x < box[2] - 1; x++) {
                int c = px[y * w + x];
                if (brightest(c) >= DARK) votes[kindOf(c).ordinal()]++;
            }
        }
        int best = 0;
        for (int i = 1; i < votes.length; i++) if (votes[i] > votes[best]) best = i;
        return Kind.values()[best];
    }

    private static Kind kindOf(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        int max = brightest(c), min = Math.min(r, Math.min(g, b));
        if (max == 0 || (max - min) / (double) max < 0.2) return Kind.OFF; // white or grey
        double d = max - min, hue;
        if (max == r) hue = 60 * (((g - b) / d + 6) % 6);
        else if (max == g) hue = 60 * ((b - r) / d + 2);
        else hue = 60 * ((r - g) / d + 4);
        if (hue < 18) return Kind.OFF;    // red
        if (hue < 53) return Kind.ORANGE;
        if (hue < 70) return Kind.OFF;    // yellow is leave
        if (hue < 170) return Kind.GREEN;
        if (hue < 250) return Kind.BLUE;
        return Kind.OFF;                  // purple or red
    }

    private boolean isGrey(int[] box) {
        int grey = 0, all = 0;
        for (int y = box[1] + 1; y < box[3] - 1; y++) {
            for (int x = box[0] + 1; x < box[2] - 1; x++) {
                int c = px[y * w + x];
                int max = brightest(c);
                if (max < DARK) continue;
                int min = Math.min((c >> 16) & 255, Math.min((c >> 8) & 255, c & 255));
                all++;
                if (max < 220 && max - min < max * 0.12) grey++;
            }
        }
        return grey > all / 2;
    }

    /** Whether two name cells show the same writing, allowing a small shift. */
    private boolean sameText(int[] a, int[] b) {
        if (Math.abs((a[2] - a[0]) - (b[2] - b[0])) > 3) return false;
        float[][] one = Recognizer.ink(px, w, a), two = Recognizer.ink(px, w, b);
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                double differ = 0, total = 0;
                for (int y = 0; y < one.length; y++) {
                    for (int x = 0; x < one[0].length; x++) {
                        float p = one[y][x];
                        int yy = y + dy, xx = x + dx;
                        float q = yy >= 0 && yy < two.length && xx >= 0 && xx < two[0].length
                                ? two[yy][xx] : 0;
                        differ += Math.abs(p - q);
                        total += p + q;
                    }
                }
                if (total > 10 && differ / total < 0.2) return true;
            }
        }
        return false;
    }
}
