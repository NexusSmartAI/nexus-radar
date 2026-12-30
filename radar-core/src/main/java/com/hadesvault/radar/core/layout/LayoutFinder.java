/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.layout;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Finds where one view ends and the next begins, from several pictures of one video. Two signs count. At a join the
 * brightness makes a step in most rows, again and again at the same place. And very wide lenses leave dark corners, so two of
 * them side by side have a dark valley between them that no picture ever lights up. Each half of a join is tested alone: with
 * a black place in the picture only the other half can show it. The search goes on inside of each part that it found.
 *
 * <p>The steps are found on the real points of the picture, so a video that was made smaller may hide them. What the search does
 * not know, like a small picture inside of a big one, is noticed by {@link OtherLines}. One thread.
 */
public final class LayoutFinder {
    private static final int GRID = ViewPart.GRID;
    /** Points before and after a join that are read. */
    private static final int AROUND = 12;
    /** A line of a few points can be drawn between two views. */
    private static final int LINE = 2;
    /** Points from a join to the place beside it: two blocks of the coded video, so that their edges count at both. */
    private static final int BESIDE = 32;
    /** Every so many rows and columns are read. */
    private static final int STEP = 8;
    /** Of the map of the brightest values: columns and rows of each twelfth. */
    private static final int COLUMNS = 20, ROWS = 11;
    static final int MAP_W = GRID * COLUMNS, MAP_H = GRID * ROWS;
    /** Smaller pictures leave no room between two joins. */
    static final int LEAST_W = MAP_W, LEAST_H = GRID * (AROUND + 1);
    /** A step: so many grey values, and so many times the usual change beside it. */
    private static final int LEAST_STEP = 4;
    private static final float TIMES = 3, NOISE = 0.7f;
    /** Share of the rows with a step at which a join is as likely as none. */
    private static final float STEPS_EVEN = 0.28f;
    /** Share of lit points in the valley and beside it, where a join is as likely as none. */
    private static final float VALLEY_EVEN = 0.25f, BESIDE_EVEN = 0.5f;
    /** The same with the brightness beside the valley: how deep it is, in how many lines, and how bright it must be beside it. */
    private static final float DEEP = 0.4f, DEEP_EVEN = 0.55f, DEEP_LIGHT = 25;
    private static final int VIDEO_BLACK = 16;
    /** Never brighter than this: nothing is shown there. Black is 16 in most videos. */
    private static final int BLACK = 30;
    /** The brightest twentieth of all points must reach this, else it is too dark to see anything. */
    private static final int LIGHT = 60;
    /** Average change of a point between two pictures. With less the car stood still, and a pole can look like a join. */
    private static final float MOVED = 3;
    private static final float STILL_SURE = 0.4f;
    /** With a line that the found views do not explain. */
    private static final float LINE_SURE = 0.3f;
    /** A valley beside the halves and thirds. */
    private static final float OTHER_VALLEY = 0.6f;
    private static final int DEPTH = 3;
    private static final float CLEAR = 0.35f, ONE_HALF = 0.45f;
    /** How sure a join beside a black place can be at the most. */
    private static final float BLACK_SHARP = 0.8f, BLACK_GOES_ON = 0.6f;
    /** From this value on a point is lit. */
    private static final int LIT = 50;

    /** Join between columns or rows, its place, and the twelfth along it: how many lines had a step. */
    private final int[][] stepsV = new int[GRID][GRID], stepsH = new int[GRID][GRID];
    /** The same at a place beside each join where none can be: so many steps are only the picture itself. */
    private final int[][] besideV = new int[GRID][GRID], besideH = new int[GRID][GRID];
    private final int[] linesV = new int[GRID], linesH = new int[GRID];
    /** The brightest value of each place in all pictures, and the last value. */
    private final byte[] most = new byte[MAP_W * MAP_H];
    private final byte[] last = new byte[MAP_W * MAP_H];
    private final int[] changes = new int[2 * AROUND];
    private final int[] sorted = new int[2 * AROUND];
    private final OtherLines lines = new OtherLines();
    private byte[] row = {};
    private byte[] rows = {};
    private int pictures;
    private long changed;
    private float sure;

    /** Takes over what is needed of it; nothing of the picture is kept as a picture. */
    public void add(Luma p) {
        int w = p.width();
        int h = p.height();
        if (w < LEAST_W || h < LEAST_H) throw new IllegalArgumentException("picture too small");
        if (row.length < w) row = new byte[w];
        for (int y = STEP / 2; y < h; y += STEP) {
            p.row(y, row);
            int along = y * GRID / h;
            linesV[along]++;
            for (int k = 1; k < GRID; k++) {
                int from = k * w / GRID - AROUND;
                if (step(row, from)) stepsV[k][along]++;
                if (step(row, from + beside(k))) besideV[k][along]++;
            }
        }
        int across = (w - STEP / 2 - 1) / STEP + 1;
        if (rows.length < across * 2 * AROUND) rows = new byte[across * 2 * AROUND];
        for (int k = 1; k < GRID; k++) {
            int from = k * h / GRID - AROUND;
            rows(p, from, w, across, stepsH[k]);
            rows(p, from + beside(k), w, across, besideH[k]);
        }
        for (int c = 0; c < across; c++) linesH[(STEP / 2 + c * STEP) * GRID / w]++;
        for (int y = 0, i = 0; y < MAP_H; y++) {
            p.row((2 * y + 1) * h / (2 * MAP_H), row);
            for (int x = 0; x < MAP_W; x++, i++) {
                int v = row[(2 * x + 1) * w / (2 * MAP_W)] & 0xFF;
                if (pictures > 0) changed += Math.abs(v - (last[i] & 0xFF));
                last[i] = (byte) v;
                if (v > (most[i] & 0xFF)) most[i] = (byte) v;
            }
        }
        lines.add(p);
        pictures++;
    }

    private static int beside(int k) {
        return k <= GRID / 2 ? BESIDE : -BESIDE;
    }

    /** Counts the steps from row to row. */
    private void rows(Luma p, int from, int w, int across, int[] steps) {
        for (int i = 0; i < 2 * AROUND; i++) {
            p.row(from + i, row);
            for (int c = 0; c < across; c++) rows[c * 2 * AROUND + i] = row[STEP / 2 + c * STEP];
        }
        for (int c = 0; c < across; c++) if (step(rows, c * 2 * AROUND)) steps[(STEP / 2 + c * STEP) * GRID / w]++;
    }

    /** Whether the change in the middle of these points is much bigger than the changes around it. */
    private boolean step(byte[] in, int from) {
        int middle = AROUND - 1;
        for (int i = 0; i < 2 * AROUND - 1; i++) {
            changes[i] = Math.abs((in[from + i + 1] & 0xFF) - (in[from + i] & 0xFF));
        }
        int most = 0;
        int n = 0;
        for (int i = 0; i < 2 * AROUND - 1; i++) {
            if (Math.abs(i - middle) <= LINE) most = Math.max(most, changes[i]);
            else if (Math.abs(i - middle) > LINE + 1) sorted[n++] = changes[i];
        }
        if (most <= LEAST_STEP) return false;
        Arrays.sort(sorted, 0, n);
        return most > TIMES * ((sorted[(n - 1) / 2] + sorted[n / 2]) / 2f + NOISE);
    }

    public int pictures() {
        return pictures;
    }

    /** Too dark for any answer. */
    public boolean dark() {
        int[] count = new int[256];
        for (byte b : most) count[b & 0xFF]++;
        int left = most.length / 20;
        int v = 255;
        while (v > 0 && (left -= count[v]) > 0) v--;
        return v < LIGHT;
    }

    /** The pictures differ: the car was moving, or the street around it. */
    public boolean moved() {
        return pictures > 1 && changed >= MOVED * most.length * (pictures - 1);
    }

    /** @return null before the first picture or when it is too dark */
    public Layout find() {
        if (pictures == 0 || dark()) return null;
        List<ViewPart> views = new ArrayList<>();
        List<ViewPart> empty = new ArrayList<>();
        sure = 1;
        split(ViewPart.WHOLE, DEPTH, views, empty);
        if (views.isEmpty()) return null;
        if (!moved()) sure = Math.min(sure, STILL_SURE);
        List<ViewPart> all = new ArrayList<>(views);
        all.addAll(empty);
        boolean more = sure > LINE_SURE && lines.besides(all, this::black);
        for (ViewPart p : views) more = more || sure > LINE_SURE && valleyBeside(p);
        if (more) sure = LINE_SURE;
        return new Layout(views, empty, sure);
    }

    private void split(ViewPart p, int depth, List<ViewPart> views, List<ViewPart> empty) {
        if (black(p)) {
            empty.add(p);
            return;
        }
        // 0 to 2: between columns, at a third, the half and two thirds. 3 to 5: between rows.
        float[] join = new float[6];
        float[] doubt = new float[6];
        for (int i = 0; i < 6 && depth > 0; i++) {
            boolean columns = i < 3;
            int size = columns ? p.right - p.left : p.bottom - p.top;
            int at = size * (2 + i % 3) / 6;
            if (size * (2 + i % 3) % 6 != 0) continue;
            test(p, columns, (columns ? p.left : p.top) + at, Math.min(at, size - at));
            join[i] = whole;
            doubt[i] = part;
        }
        int best = 0;
        for (int i = 1; i < 6; i++) if (join[i] > join[best]) best = i;
        if (join[best] <= 0.5f && besideBlack(p, depth, views, empty)) return;
        if (join[best] <= 0.5f) {
            // One view. A half of a join that was very clear although the other half was not speaks against it; the edge of the
            // own car can look a little like that.
            for (int i = 0; i < 6; i++) {
                sure = Math.min(sure, Math.max(0, clear(Math.max(join[i], doubt[i] - ONE_HALF))));
            }
            views.add(p);
            return;
        }
        sure = Math.min(sure, clear(join[best]));
        boolean columns = best < 3;
        int from = columns ? p.left : p.top;
        int size = columns ? p.right - p.left : p.bottom - p.top;
        // Both thirds together are three views in a row.
        boolean three = best % 3 != 1 && join[columns ? 0 : 3] > 0.5f && join[columns ? 2 : 5] > 0.5f;
        int[] cuts = three ? new int[]{size / 3, size * 2 / 3} : new int[]{size * (2 + best % 3) / 6};
        int begin = from;
        for (int i = 0; i <= cuts.length; i++) {
            int end = i < cuts.length ? from + cuts[i] : from + size;
            split(columns ? new ViewPart(begin, p.top, end, p.bottom) : new ViewPart(p.left, begin, p.right, end),
                    depth - 1, views, empty);
            begin = end;
        }
    }

    /** How far a value is from the middle, where a join is as likely as none; 1 when it is far enough. */
    private static float clear(float v) {
        return Math.min(1, Math.abs(v - 0.5f) / CLEAR);
    }

    /**
     * A part that is black on one side only. Its edge is a join when it is sharp, or when the join goes on beyond this part.
     * Else it can as well be the night sky, and the user must be asked.
     */
    private boolean besideBlack(ViewPart p, int depth, List<ViewPart> views, List<ViewPart> empty) {
        for (int i = 0; i < 6 && depth > 0; i++) {
            boolean columns = i < 3;
            int size = columns ? p.right - p.left : p.bottom - p.top;
            if (size * (2 + (i + 1) % 3) % 6 != 0) continue;
            // The half first, then the thirds.
            int at = (columns ? p.left : p.top) + size * (2 + (i + 1) % 3) / 6;
            ViewPart a = columns ? new ViewPart(p.left, p.top, at, p.bottom) : new ViewPart(p.left, p.top, p.right, at);
            ViewPart b = columns ? new ViewPart(at, p.top, p.right, p.bottom) : new ViewPart(p.left, at, p.right, p.bottom);
            if (black(a) == black(b)) continue;
            int from = columns ? p.top : p.left;
            int to = columns ? p.bottom : p.right;
            int room = Math.min(at, GRID - at);
            boolean goesOn = from > 0 && half(columns, at, 0, from, room) > 0.5f
                    || to < GRID && half(columns, at, to, GRID, room) > 0.5f;
            sure = Math.min(sure, share(columns, at, from, to) > STEPS_EVEN ? BLACK_SHARP : goesOn ? BLACK_GOES_ON : 0);
            split(a, depth - 1, views, empty);
            split(b, depth - 1, views, empty);
            return true;
        }
        return false;
    }

    /** Results of {@link #test}: for the whole join, and for its clearer half. */
    private float whole;
    private float part;

    private void test(ViewPart p, boolean columns, int at, int room) {
        int from = columns ? p.top : p.left;
        int to = columns ? p.bottom : p.right;
        int middle = (from + to) / 2;
        if (middle == from) {
            whole = part = half(columns, at, from, to, room);
            return;
        }
        float a = half(columns, at, from, middle, room);
        float b = half(columns, at, middle, to, room);
        part = Math.max(a, b);
        // A black half cannot show the join, so the other one decides.
        whole = a < 0 ? b : b < 0 ? a : Math.min(a, b);
        whole = Math.max(0, whole);
        part = Math.max(0, part);
    }

    /** @return 0 surely no join, 1 surely one, -1 when it cannot be seen because one side of it is black */
    private float half(boolean columns, int at, int from, int to, int room) {
        ViewPart before = columns ? new ViewPart(at - room, from, at, to) : new ViewPart(from, at - room, to, at);
        ViewPart after = columns ? new ViewPart(at, from, at + room, to) : new ViewPart(from, at, to, at + room);
        if (black(before) || black(after)) return -1;
        float share = share(columns, at, from, to);
        float byStep = share < STEPS_EVEN ? share / (2 * STEPS_EVEN) : Math.min(1, 0.5f + (share - STEPS_EVEN) * 1.5f);
        return Math.max(byStep, valley(columns, at, from, to, room));
    }

    /** Share of the rows or columns with a step at this place, without those that a place beside it has too. */
    private float share(boolean columns, int at, int from, int to) {
        int steps = 0;
        int usual = 0;
        int lines = 0;
        for (int i = from; i < to; i++) {
            steps += (columns ? stepsV : stepsH)[at][i];
            usual += (columns ? besideV : besideH)[at][i];
            lines += (columns ? linesV : linesH)[i];
        }
        return Math.max(0, (float) (steps - usual) / Math.max(1, lines - usual));
    }

    /**
     * A dark valley through a whole view at a place where the search does not look: two very wide lenses side by side with
     * unusual sizes.
     */
    private boolean valleyBeside(ViewPart p) {
        for (boolean columns : new boolean[]{true, false}) {
            int unit = columns ? COLUMNS : ROWS;
            int begin = (columns ? p.left : p.top) * unit;
            int end = (columns ? p.right : p.bottom) * unit;
            int from = columns ? p.top : p.left;
            int to = columns ? p.bottom : p.right;
            int room = (end - begin) / 4;
            if (to - from < 2 || room < unit) continue;
            int middle = (from + to) / 2;
            for (int c = begin + room; c <= end - room; c++) {
                if (valley(columns, c, from, middle, room, unit) > OTHER_VALLEY
                        && valley(columns, c, middle, to, room, unit) > OTHER_VALLEY) return true;
            }
        }
        return false;
    }

    private float valley(boolean columns, int at, int from, int to, int room) {
        int unit = columns ? COLUMNS : ROWS;
        return valley(columns, at * unit, from, to, room * unit, unit);
    }

    /** @param centre and width: in points of the map */
    private float valley(boolean columns, int centre, int from, int to, int width, int unit) {
        float middle = 1;
        for (int i = centre - Math.max(1, width / 25); i < centre + Math.max(1, width / 25); i++) {
            middle = Math.min(middle, lit(columns, i, from, to));
        }
        float beside = Math.min(lit(columns, centre - width * 3 / 5, centre - width / 5, from, to),
                lit(columns, centre + width / 5, centre + width * 3 / 5, from, to));
        float dark = middle < VALLEY_EVEN ? 1 - middle / (2 * VALLEY_EVEN) : Math.max(0, 0.5f - (middle - VALLEY_EVEN));
        float light = beside < BESIDE_EVEN ? beside / (2 * BESIDE_EVEN) : Math.min(1, beside);
        return Math.max(Math.min(dark, light), deep(columns, centre, width, from, to));
    }

    /**
     * The same from line to line: light that falls into a lens brightens its corners too, but they stay much darker than the
     * picture beside them.
     */
    private float deep(boolean columns, int centre, int width, int from, int to) {
        int unit = columns ? ROWS : COLUMNS;
        int near = Math.max(1, width / 25);
        int n = 0;
        for (int i = from * unit; i < to * unit; i++) {
            float beside = Math.min(average(columns, i, centre - width * 3 / 5, centre - width / 5),
                    average(columns, i, centre + width / 5, centre + width * 3 / 5));
            if (beside < DEEP_LIGHT) continue;
            int least = 255;
            for (int k = centre - near; k < centre + near; k++) least = Math.min(least, map(columns, i, k));
            if (least - VIDEO_BLACK < DEEP * beside) n++;
        }
        float share = (float) n / ((to - from) * unit);
        return share < DEEP_EVEN ? share / (2 * DEEP_EVEN) : Math.min(1, 0.5f + (share - DEEP_EVEN) / (2 * (0.85f - DEEP_EVEN)));
    }

    /** Above black. */
    private float average(boolean columns, int line, int first, int end) {
        int sum = 0;
        for (int k = first; k < end; k++) sum += map(columns, line, k);
        return (float) sum / Math.max(1, end - first) - VIDEO_BLACK;
    }

    /** @param line row for a join between columns; along: the place across it */
    private int map(boolean columns, int line, int along) {
        return most[columns ? line * MAP_W + along : along * MAP_W + line] & 0xFF;
    }

    private float lit(boolean columns, int first, int end, int from, int to) {
        float sum = 0;
        for (int i = first; i < end; i++) sum += lit(columns, i, from, to);
        return sum / Math.max(1, end - first);
    }

    /** Share of the points in one column or row of the map that were lit at least once. */
    private float lit(boolean columns, int line, int from, int to) {
        int unit = columns ? ROWS : COLUMNS;
        int n = 0;
        for (int i = from * unit; i < to * unit; i++) {
            if ((most[columns ? i * MAP_W + line : line * MAP_W + i] & 0xFF) > LIT) n++;
        }
        return (float) n / ((to - from) * unit);
    }

    /**
     * All four corners of a view stayed black while its middle was lit: the picture of a very wide lens is round. A lens can
     * be just as wide without showing it, so "no" proves nothing.
     */
    boolean roundPicture(ViewPart p) {
        int left = p.left * COLUMNS;
        int right = p.right * COLUMNS;
        int top = p.top * ROWS;
        int bottom = p.bottom * ROWS;
        int w = Math.max(1, (right - left) / 16);
        int h = Math.max(1, (bottom - top) / 12);
        return dim(left, top, w, h) && dim(right - w, top, w, h) && dim(left, bottom - h, w, h) && dim(right - w, bottom - h, w, h)
                && !black(p);
    }

    /** At the very edge some light can fall in, so most points decide. */
    private boolean dim(int left, int top, int w, int h) {
        int n = 0;
        for (int y = top; y < top + h; y++) for (int x = left; x < left + w; x++) if ((most[y * MAP_W + x] & 0xFF) < LIT) n++;
        return n * 10 >= w * h * 7;
    }

    private boolean black(ViewPart p) {
        return black(p.left, p.top, p.right, p.bottom);
    }

    /** In twelfths, but not only whole ones. */
    private boolean black(float left, float top, float right, float bottom) {
        int bright = 0;
        int all = 0;
        for (int y = Math.round(top * ROWS); y < Math.round(bottom * ROWS); y++) {
            for (int x = Math.round(left * COLUMNS); x < Math.round(right * COLUMNS); x++, all++) {
                if ((most[y * MAP_W + x] & 0xFF) > BLACK) bright++;
            }
        }
        // A word or the time can stand in a black place.
        return bright < all * 0.04f;
    }
}
