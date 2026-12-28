/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import java.util.Arrays;

/**
 * Finds the two lines of the own lane in a straight picture. Below the horizon a line on a flat road is
 * x = middle + slope * (row - horizon). All lines of a lane meet at one point of the horizon. So one middle and one
 * horizon are searched that fit to a left and a right line together. No memory; worker thread only.
 */
final class LaneFinder {
    private static final int W = Sight.GREY_W;
    private static final int H = Sight.GREY_H;
    private static final int FIRST = 10;
    private static final int STEP = 2;
    private static final int MAX_ROWS = H / STEP;
    private static final int MAX_POINTS = MAX_ROWS * 12;
    /** The car pitches, so the horizon is a little higher or lower than drawn. */
    private static final int PITCH = 6;
    private static final int MIDDLES = 33;
    private static final int MIDDLE_STEP = 4;
    private static final int SLOPES = 121;
    private static final float SLOPE_STEP = 0.1f;
    private static final int MIN_ROWS = 7;
    /** Width of the lane as a difference of slopes: about lane width divided by the height of the camera. */
    private static final float MIN_WIDTH = 1.2f;
    private static final float MAX_WIDTH = 9;

    boolean found;
    /** Slopes of the lines; the left one is usually negative. */
    float left, right;

    private final int[] px = new int[MAX_POINTS];
    private final int[] py = new int[MAX_POINTS];
    private final int[] votes = new int[SLOPES];
    private final int[] voted = new int[SLOPES];
    private final int[] steps = new int[256];
    private int points;
    private int rows;
    private float fitted;

    void look(byte[] grey, int horizon) {
        found = false;
        collect(grey, horizon);
        if (points < 2 * MIN_ROWS) return;
        int best = 0;
        int bestLeft = 0, bestRight = 0, bestMiddle = 0, bestPitch = 0;
        for (int pitch = -PITCH; pitch <= PITCH; pitch += 2) {
            for (int m = 0; m < MIDDLES; m++) {
                int middle = W / 2 + (m - MIDDLES / 2) * MIDDLE_STEP;
                vote(horizon + pitch, middle);
                int first = FIRST - pitch;
                int l = SLOPES / 2;
                while (l >= 0 && !line(l, middle, first)) l--;
                int r = SLOPES / 2 + 1;
                while (r < SLOPES && !line(r, middle, first)) r++;
                if (l < 0 || r >= SLOPES) continue;
                // The strongest bin of the same line.
                if (l > 0 && votes[l - 1] > votes[l]) l--;
                if (r < SLOPES - 1 && votes[r + 1] > votes[r]) r++;
                int sum = votes[l] + votes[r];
                if (sum < best || sum == best && Math.abs(pitch) >= Math.abs(bestPitch)) continue;
                best = sum;
                bestLeft = l;
                bestRight = r;
                bestMiddle = middle;
                bestPitch = pitch;
            }
        }
        if (best == 0) return;
        if (!fit(horizon + bestPitch, bestMiddle, slope(bestLeft))) return;
        left = fitted;
        if (!fit(horizon + bestPitch, bestMiddle, slope(bestRight))) return;
        right = fitted;
        found = right - left >= MIN_WIDTH && right - left <= MAX_WIDTH;
    }

    private static float slope(int bin) {
        return (bin - SLOPES / 2) * SLOPE_STEP;
    }

    /** Points that are brighter than the road on both sides, at most one lane line wide. */
    private void collect(byte[] grey, int horizon) {
        points = 0;
        rows = 0;
        for (int y = horizon + FIRST; y < H * 19 / 20; y += STEP) {
            int d = y - horizon;
            int wide = Math.max(2, Math.round(0.25f * d));
            int line = y * W;
            int limit = Math.max(Thresholds.LANE_MIN_CONTRAST, 4 * flicker(grey, line));
            rows++;
            int inRow = 0;
            int from = -1;
            for (int x = wide + 1; x <= W - wide - 1; x++) {
                boolean hit = false;
                if (x < W - wide - 1) {
                    int c = mean(grey, line + x);
                    hit = c - mean(grey, line + x - wide) >= limit && c - mean(grey, line + x + wide) >= limit;
                }
                if (hit && from < 0) from = x;
                if (hit || from < 0) continue;
                // Drops of rain and single bright points are thinner than a line.
                if (x - from >= Math.round(0.06f * d) && inRow++ < 12 && points < MAX_POINTS) {
                    px[points] = (from + x - 1) / 2;
                    py[points++] = y;
                }
                from = -1;
            }
        }
    }

    private static int mean(byte[] g, int at) {
        return ((g[at - 1] & 0xFF) + (g[at] & 0xFF) + (g[at + 1] & 0xFF)) / 3;
    }

    /** The usual difference of neighbours in this row: noise and rough ground. */
    private int flicker(byte[] g, int line) {
        Arrays.fill(steps, 0);
        for (int x = 1; x < W; x++) steps[Math.abs((g[line + x] & 0xFF) - (g[line + x - 1] & 0xFF))]++;
        int n = 0;
        int i = 0;
        while (n + steps[i] < W / 2) n += steps[i++];
        return i;
    }

    private void vote(int horizon, int middle) {
        Arrays.fill(votes, 0);
        Arrays.fill(voted, -1);
        for (int i = 0; i < points; i++) {
            int bin = Math.round((px[i] - middle) / (SLOPE_STEP * (py[i] - horizon))) + SLOPES / 2;
            if (bin < 0 || bin >= SLOPES || voted[bin] == py[i]) continue;
            voted[bin] = py[i];
            votes[bin]++;
        }
    }

    /** Whether it is seen in enough of the rows where this line is inside the picture. @param first distance of the first row from the horizon */
    private boolean line(int bin, int middle, int first) {
        if (votes[bin] < MIN_ROWS) return false;
        float s = slope(bin);
        float room = s < 0 ? middle : W - middle;
        int possible = s == 0 ? rows : Math.min(rows, (int) ((room / Math.abs(s) - first) / STEP) + 1);
        return votes[bin] >= Thresholds.LANE_MIN_ROWS * possible;
    }

    /** Least squares through the points near the found line. */
    private boolean fit(int horizon, int middle, float slope) {
        double n = 0, d = 0, x = 0, dd = 0, dx = 0;
        for (int i = 0; i < points; i++) {
            int down = py[i] - horizon;
            if (Math.abs(px[i] - middle - slope * down) > 1.5f + SLOPE_STEP * down) continue;
            n++;
            d += down;
            x += px[i];
            dd += down * down;
            dx += down * px[i];
        }
        double spread = n * dd - d * d;
        if (n < MIN_ROWS || spread <= 0) return false;
        fitted = (float) ((n * dx - d * x) / spread);
        return true;
    }
}
