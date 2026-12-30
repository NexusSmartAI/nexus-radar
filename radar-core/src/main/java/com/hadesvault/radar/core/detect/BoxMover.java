/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

/**
 * Moves boxes with the picture between two looks of the detector, so that the marks neither lag behind nor blink. It looks
 * where the points of a box have gone from one small grey picture to the next. Without a clear answer the box stays where it
 * is. One thread only; no memory is taken after the start.
 */
public final class BoxMover {
    /** At most so many points in each direction are compared. */
    private static final int GRID = 12;
    /** Farthest move that is found, in points of the grey picture. */
    static final int REACH = 24;
    private static final int COARSE = 3;
    /** A move counts only when the picture fits there so much better than without it. */
    private static final float BETTER = 0.8f;
    /** Average miss of a point above which the thing has changed too much, or is hidden. */
    private static final int MOST_MISS = 30;
    /**
     * The same as a share of the detail of the thing. With all of it a box soon settles on the road or a wall and counts as
     * followed. Measured with replayed drives: 0.7 leaves fewer wrong marks, but hides more real things; for faster looks.
     */
    private static final float MOST_OF_DETAIL = 0.8f;
    /** Below this difference between its points a thing has no pattern that could be followed. */
    private static final int LEAST_DETAIL = 6;

    private final int width;
    private final int height;
    private final int[] xs = new int[GRID];
    private final int[] ys = new int[GRID];
    private final int[] points = new int[GRID * GRID];
    private int nx;
    private int ny;
    /** The last answer, as shares of the picture. */
    float dx;
    float dy;
    /** The last answer: what was in the box is not there any more, and it was not found near by either. */
    boolean lost;

    public BoxMover(int width, int height) {
        this.width = width;
        this.height = height;
    }

    /** @return true when the box has moved; by how much is in dx and dy */
    boolean find(byte[] before, byte[] now, float left, float top, float right, float bottom) {
        dx = dy = 0;
        lost = false;
        int detail = read(before, left, top, right, bottom);
        if (detail < LEAST_DETAIL) return false;
        int count = nx * ny;
        int still = miss(now, 0, 0, Integer.MAX_VALUE);
        if (still <= count * 2) return false; // The picture has not changed here.
        int best = still;
        int bx = 0;
        int by = 0;
        for (int y = -REACH; y <= REACH; y += COARSE) {
            for (int x = -REACH; x <= REACH; x += COARSE) {
                int m = miss(now, x, y, best);
                if (m >= best) continue;
                best = m;
                bx = x;
                by = y;
            }
        }
        int cx = bx;
        int cy = by;
        for (int y = cy - COARSE + 1; y < cy + COARSE; y++) {
            for (int x = cx - COARSE + 1; x < cx + COARSE; x++) {
                int m = miss(now, x, y, best);
                if (m >= best) continue;
                best = m;
                bx = x;
                by = y;
            }
        }
        lost = best > count * Math.min(MOST_MISS, MOST_OF_DETAIL * detail);
        if (lost || best > BETTER * still) return false;
        dx = (float) bx / width;
        dy = (float) by / height;
        return bx != 0 || by != 0;
    }

    /** Takes points from the inner part of the box; its edges show the background. @return their average difference */
    private int read(byte[] before, float left, float top, float right, float bottom) {
        nx = spread(xs, left, right, width);
        ny = spread(ys, top, bottom, height);
        if (nx < 3 || ny < 3) return 0;
        int sum = 0;
        for (int j = 0, i = 0; j < ny; j++) {
            for (int k = 0; k < nx; k++) sum += points[i++] = before[ys[j] * width + xs[k]] & 0xFF;
        }
        int middle = sum / (nx * ny);
        int off = 0;
        for (int i = 0; i < nx * ny; i++) off += Math.abs(points[i] - middle);
        return off / (nx * ny);
    }

    private static int spread(int[] out, float from, float to, int size) {
        float inner = (to - from) * 0.1f;
        int a = Math.max(0, Math.round((from + inner) * size));
        int b = Math.min(size - 1, Math.round((to - inner) * size) - 1);
        int n = Math.min(GRID, b - a + 1);
        for (int i = 0; i < n; i++) out[i] = n == 1 ? a : a + (b - a) * i / (n - 1);
        return n;
    }

    /** Points that would leave the picture count as a fair miss, so that moves to the outside stay possible. */
    private int miss(byte[] now, int x, int y, int stop) {
        int sum = 0;
        int i = 0;
        for (int j = 0; j < ny; j++) {
            int row = ys[j] + y;
            if (row < 0 || row >= height) {
                sum += nx * MOST_MISS;
                i += nx;
                continue;
            }
            row *= width;
            for (int k = 0; k < nx; k++, i++) {
                int column = xs[k] + x;
                sum += column < 0 || column >= width ? MOST_MISS : Math.abs(points[i] - (now[row + column] & 0xFF));
            }
            if (sum >= stop) return sum;
        }
        return sum;
    }

    /**
     * New answers of the detector belong to an older picture; afterwards they fit to the newest one. What was lost on the way
     * is left out: nobody knows where it is now, and its old place is mostly empty road.
     */
    public void move(byte[] before, byte[] now, PostProcess answers) {
        for (int i = answers.count - 1; i >= 0; i--) {
            move(before, now, answers.found[i]);
            if (lost) answers.remove(i);
        }
    }

    void move(byte[] before, byte[] now, Detection d) {
        if (!find(before, now, d.left, d.top, d.right, d.bottom)) return;
        d.left = PostProcess.clamp(d.left + dx);
        d.right = PostProcess.clamp(d.right + dx);
        d.top = PostProcess.clamp(d.top + dy);
        d.bottom = PostProcess.clamp(d.bottom + dy);
    }

    public void move(byte[] before, byte[] now, Tracker objects) {
        for (int i = 0; i < objects.count; i++) {
            Track t = objects.tracks[i];
            if (find(before, now, t.left, t.top, t.right, t.bottom)) t.shift(dx, dy);
            else t.lost |= lost;
        }
    }
}
