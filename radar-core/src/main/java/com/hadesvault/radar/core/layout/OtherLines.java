/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.layout;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Straight upright or level lines that stay at the same place in all pictures, wherever they are. The finder looks for joins
 * only at the halves and thirds, and only for narrow ones. A small picture inside of a big one, a wide line between two views,
 * or views of unusual sizes show such a line somewhere else. What it means is not known here, but then the division that was
 * found is not the whole truth. One thread.
 */
final class OtherLines {
    private static final int GRID = ViewPart.GRID;
    /** Every so many rows and columns are read. */
    private static final int STEP = 8;
    /** Points on each side that give the usual change, without those beside the step. */
    private static final int AROUND = 10, BESIDE = 2;
    private static final int LEAST_STEP = 4;
    private static final float TIMES = 3, NOISE = 0.7f;
    /** In so many of its rows a line must be seen at least, for so many twelfths of the picture in a row. */
    private static final float SEEN = 0.3f;
    private static final int LENGTH = 2;
    /** Alone it must be longer and clearer: in some views a part of the own car shows such a short line. */
    private static final int ALONE_LENGTH = 3;
    private static final float CLEAR = 0.5f, ALONE_SEEN = 0.65f;
    /** At a corner one of the two lines must be so clear. */
    private static final float CORNER_SEEN = 0.7f;
    /** So many lines close to each other are something in the picture, like a grille or a seam. */
    private static final int MANY = 3, SAME = 3;
    /** A line so near to a join belongs to it. */
    private static final int NEAR = 16;

    private int width;
    private int height;
    /** Steps after each column, and after each row, for each twelfth along it. */
    private short[] upright = {};
    private short[] level = {};
    private final int[] rows = new int[GRID];
    private final int[] columns = new int[GRID];
    private byte[] row = {};
    /** Every so many columns, one after the other. */
    private byte[] turned = {};
    private int[] sum = {};

    void add(Luma p) {
        if (p.width() != width || p.height() != height) begin(p.width(), p.height());
        int across = width / STEP;
        for (int y = 0; y < height; y++) {
            p.row(y, row);
            for (int c = 0; c < across; c++) turned[c * height + y] = row[c * STEP + STEP / 2];
            if (y % STEP != STEP / 2) continue;
            int along = y * GRID / height;
            rows[along]++;
            steps(row, 0, width, upright, along);
        }
        for (int c = 0; c < across; c++) {
            int along = (c * STEP + STEP / 2) * GRID / width;
            columns[along]++;
            steps(turned, c * height, height, level, along);
        }
    }

    private void begin(int w, int h) {
        width = w;
        height = h;
        upright = new short[w * GRID];
        level = new short[h * GRID];
        row = new byte[w];
        turned = new byte[w / STEP * h];
        sum = new int[Math.max(w, h) + 1];
        Arrays.fill(rows, 0);
        Arrays.fill(columns, 0);
    }

    /** Counts where a change is much bigger than the changes around it. */
    private void steps(byte[] in, int from, int n, short[] out, int along) {
        for (int i = 0; i < n - 1; i++) sum[i + 1] = sum[i] + change(in, from + i);
        for (int i = AROUND; i < n - 1 - AROUND; i++) {
            int d = sum[i + 1] - sum[i];
            if (d <= LEAST_STEP) continue;
            int beside = sum[i - BESIDE] - sum[i - AROUND] + sum[i + 1 + AROUND] - sum[i + 1 + BESIDE];
            if (d > TIMES * ((float) beside / (2 * (AROUND - BESIDE)) + NOISE)) out[i * GRID + along]++;
        }
    }

    private static int change(byte[] in, int i) {
        return Math.abs((in[i + 1] & 0xFF) - (in[i] & 0xFF));
    }

    /** Tells whether a part of the picture is black in all pictures; the edges in twelfths, but not whole ones. */
    interface Black {
        boolean black(float left, float top, float right, float bottom);
    }

    private static final class Line {
        final int at;
        /** In twelfths along it. */
        final int from;
        final int to;
        final float seen;

        Line(int at, int from, int to, float seen) {
            this.at = at;
            this.from = from;
            this.to = to;
            this.seen = seen;
        }
    }

    /**
     * @return whether there is a long line that no edge of these parts explains, or two short ones that meet like the corner of
     * a smaller picture. The edge of a black border is none
     */
    boolean besides(List<ViewPart> parts, Black black) {
        if (alone(lines(true, CLEAR, parts, black), width) || alone(lines(false, CLEAR, parts, black), height)) return true;
        return corner(parts, black, true) || corner(parts, black, false);
    }

    /** A clear line and a weak one that meet. @param up the clear one is upright */
    private boolean corner(List<ViewPart> parts, Black black, boolean up) {
        List<Line> clear = lines(up, CLEAR, parts, black);
        List<Line> weak = clear.isEmpty() ? clear : lines(!up, SEEN, parts, black);
        for (Line c : clear) {
            if (c.seen < CORNER_SEEN) continue;
            for (Line w : weak) if (meet(c, w.at, up ? height : width) && meet(w, c.at, up ? width : height)) return true;
        }
        return false;
    }

    /** The line ends about there. */
    private static boolean meet(Line l, int at, int size) {
        float place = (float) at * GRID / size;
        return Math.abs(place - l.from) <= 1 || Math.abs(place - l.to) <= 1;
    }

    private static boolean alone(List<Line> all, int size) {
        for (Line l : all) {
            if (l.to - l.from < ALONE_LENGTH || l.seen < ALONE_SEEN) continue;
            int close = 0;
            int last = -size;
            for (Line o : all) {
                if (Math.abs(o.at - l.at) > size / 40 || o.at - last <= SAME) continue;
                last = o.at;
                close++;
            }
            if (close < MANY) return true;
        }
        return false;
    }

    private List<Line> lines(boolean up, float least, List<ViewPart> parts, Black black) {
        List<Line> out = new ArrayList<>();
        short[] steps = up ? upright : level;
        int[] lines = up ? rows : columns;
        int size = up ? width : height;
        for (int i = AROUND; i < size - 1 - AROUND; i++) {
            int from = 0;
            float sum = 0;
            for (int k = 0; k <= GRID; k++) {
                float seen = k == GRID || lines[k] == 0 || edge(up, parts, i + 1, k, size) ? 0 : (float) steps[i * GRID + k] / lines[k];
                if (seen >= least) {
                    sum += seen;
                    continue;
                }
                float at = (i + 1f) * GRID / size;
                if (k - from >= LENGTH && !(up ? black.black(0, from, at, k) || black.black(at, from, GRID, k)
                        : black.black(from, 0, k, at) || black.black(from, at, k, GRID))) {
                    out.add(new Line(i + 1, from, k, sum / (k - from)));
                }
                from = k + 1;
                sum = 0;
            }
        }
        return out;
    }

    /** One of the parts begins or ends here, in this twelfth along the line. */
    private static boolean edge(boolean up, List<ViewPart> parts, int at, int along, int size) {
        for (ViewPart p : parts) {
            if (along < (up ? p.top : p.left) || along >= (up ? p.bottom : p.right)) continue;
            if (Math.abs((up ? p.left : p.top) * size / GRID - at) <= NEAR
                    || Math.abs((up ? p.right : p.bottom) * size / GRID - at) <= NEAR) return true;
        }
        return false;
    }
}
