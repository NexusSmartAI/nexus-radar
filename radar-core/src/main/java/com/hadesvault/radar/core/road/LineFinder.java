/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.road;

import java.util.Arrays;

/**
 * Painted lines along the road in one {@link GroundView}: narrow, brighter than the road on both sides, straight, and
 * without gaps for some length. No memory of earlier pictures. One thread only.
 */
final class LineFinder {
    static final int MOST = 6;
    private static final int W = GroundView.COLUMNS, H = GroundView.ROWS;
    /** Points of one line to its sides, in columns. */
    private static final int BESIDE = 6;
    /** The widest line and the narrowest, in columns: about 25 cm and 6 cm. */
    private static final int WIDEST = 7, NARROWEST = 2;
    private static final int IN_ROW = 16;
    /** Difference of brightness to the road. */
    static final int LEAST = 12;
    /** The slopes that are tried: sideways for one length ahead. */
    private static final int SLOPES = 25;
    private static final float SLOPE = 0.025f;
    /** Places along the middle row of the picture. */
    private static final int PLACES = W / 2 + 1;
    private static final int MIDDLE = H / 2;
    /** So many rows without a longer gap: about 1.7 m of paint. */
    static final int LONG = 12;
    private static final int GAP = 2;
    /** What {@link #paint} asks for: difference of brightness, rows, and the farthest place to the side. */
    private static final int PAINT = 28, SURE = 14;
    private static final float FARTHEST = 5.7f;
    /** Distance of a point from its line, in columns. */
    private static final float OFF = 1.6f;
    /** Two lines nearer than this, in lengths, are one. */
    private static final float APART = 0.45f;

    /** Found lines, the surest first. Each is at side[i] + slope[i] * (ahead - AHEAD). */
    int count;
    final float[] side = new float[MOST];
    final float[] slope = new float[MOST];
    final int[] rows = new int[MOST];
    /** Nearest and farthest end, in lengths ahead. */
    final float[] near = new float[MOST];
    final float[] far = new float[MOST];
    /** How much brighter than the road beside it, and how much the road differs from one side of it to the other. */
    final float[] bright = new float[MOST];
    final float[] uneven = new float[MOST];
    static final float AHEAD = GroundView.NEAR + MIDDLE * GroundView.ROW;

    private final float[][] points = new float[H][IN_ROW];
    private final int[] inRow = new int[H];
    private final short[] votes = new short[SLOPES * PLACES];
    private final byte[] voted = new byte[SLOPES * PLACES];
    private final int[] sums = new int[W + 1];
    private final int[] steps = new int[256];
    private float a, b;
    private int from, to, hits;

    void look(byte[] ground) {
        count = 0;
        for (int row = 0; row < H; row++) collect(ground, row);
        vote();
        for (int tries = 0; tries < 3 * MOST && count < MOST; tries++) {
            int best = 0;
            for (int i = 1; i < votes.length; i++) if (votes[i] > votes[best]) best = i;
            if (votes[best] < LONG) return;
            int s = best / PLACES;
            int p = best % PLACES;
            boolean good = fit(p * 2, (s - SLOPES / 2) * SLOPE * GroundView.ROW / GroundView.STEP);
            clear(p);
            if (good) keep(ground);
        }
    }

    /** Middles of all narrow bright places in this row. */
    private void collect(byte[] g, int row) {
        int line = row * W;
        Arrays.fill(steps, 0);
        for (int x = 0; x < W; x++) {
            sums[x + 1] = sums[x] + (g[line + x] & 0xFF);
            if (x > 1) steps[Math.abs((g[line + x] & 0xFF) - (g[line + x - 2] & 0xFF))]++;
        }
        int n = 0;
        int noise = 0;
        while (n + steps[noise] < W * 3 / 4) n += steps[noise++];
        int least = Math.max(LEAST, 2 * noise);
        inRow[row] = 0;
        int start = -1;
        for (int x = BESIDE + 2; x < W - BESIDE - 1; x++) {
            int c = mean(x - 1, x + 2);
            boolean hit = c - mean(x - BESIDE - 2, x - BESIDE + 1) >= least && c - mean(x + BESIDE - 1, x + BESIDE + 2) >= least;
            if (hit && start < 0) start = x;
            if (hit || start < 0) continue;
            int wide = x - start;
            if (wide >= NARROWEST && wide <= WIDEST && inRow[row] < IN_ROW) points[row][inRow[row]++] = (start + x - 1) / 2f;
            start = -1;
        }
    }

    private int mean(int from, int to) {
        return (sums[to] - sums[from]) / (to - from);
    }

    /** One vote of each row for each line that could go through its points. */
    private void vote() {
        Arrays.fill(votes, (short) 0);
        Arrays.fill(voted, (byte) -1);
        for (int row = 0; row < H; row++) {
            for (int k = 0; k < inRow[row]; k++) {
                for (int s = 0; s < SLOPES; s++) {
                    float x = points[row][k] - (s - SLOPES / 2) * SLOPE * GroundView.ROW / GroundView.STEP * (row - MIDDLE);
                    int p = Math.round(x / 2);
                    if (p < 0 || p >= PLACES) continue;
                    int bin = s * PLACES + p;
                    if (voted[bin] == row) continue;
                    voted[bin] = (byte) row;
                    votes[bin]++;
                }
            }
        }
    }

    private void clear(int p) {
        int around = Math.round(APART / GroundView.STEP / 4);
        for (int s = 0; s < SLOPES; s++) {
            for (int i = Math.max(0, p - around); i <= Math.min(PLACES - 1, p + around); i++) votes[s * PLACES + i] = 0;
        }
    }

    /** Fits a line through the points near the first guess, twice, and finds its longest part. */
    private boolean fit(float place, float steep) {
        a = place;
        b = steep;
        for (int round = 0; round < 3; round++) {
            double n = 0, sr = 0, sx = 0, srr = 0, srx = 0;
            int first = -1, last = -1, run = 0, best = 0;
            for (int row = 0; row < H; row++) {
                float x = nearest(row);
                if (Float.isNaN(x) || round == 2 && (row < from || row > to)) continue;
                int r = row - MIDDLE;
                n++;
                sr += r;
                sx += x;
                srr += r * r;
                srx += r * x;
                if (last < 0 || row - last > GAP + 1) {
                    first = row;
                    run = 0;
                }
                run++;
                last = row;
                if (round < 2 && run > best) {
                    best = run;
                    from = first;
                    to = row;
                }
            }
            if (round < 2) hits = best;
            double spread = n * srr - sr * sr;
            if (hits < LONG || spread <= 0) return false;
            b = (float) ((n * srx - sr * sx) / spread);
            a = (float) ((sx - b * sr) / n);
        }
        return Math.abs(b) <= (SLOPES / 2 + 1) * SLOPE * GroundView.ROW / GroundView.STEP;
    }

    private float nearest(int row) {
        float want = a + b * (row - MIDDLE);
        float found = Float.NaN;
        float least = OFF;
        for (int k = 0; k < inRow[row]; k++) {
            float off = Math.abs(points[row][k] - want);
            if (off > least) continue;
            least = off;
            found = points[row][k];
        }
        return found;
    }

    /**
     * Whether the found line is surely paint. Kerbs, edges of the ground and parts of cars are weaker, shorter, or have a much
     * darker or brighter side. Checked by eye on 120 found lines of a real drive.
     */
    boolean paint(int i) {
        return bright[i] >= PAINT && rows[i] >= SURE && Math.abs(uneven[i]) <= 1.4f * bright[i]
                && Math.abs(side[i]) <= FARTHEST;
    }

    private void measure(byte[] g) {
        int n = 0;
        float line = 0, left = 0, right = 0;
        for (int row = from; row <= to; row++) {
            float x = nearest(row);
            if (Float.isNaN(x)) continue;
            int i = row * W + Math.round(x);
            for (int k = -1; k <= 1; k++) {
                line += g[i + k] & 0xFF;
                left += g[i + k - BESIDE - 1] & 0xFF;
                right += g[i + k + BESIDE + 1] & 0xFF;
            }
            n += 3;
        }
        bright[count] = (line - Math.max(left, right)) / n;
        uneven[count] = (right - left) / n;
    }

    private void keep(byte[] g) {
        float at = a * GroundView.STEP - GroundView.SIDE;
        for (int i = 0; i < count; i++) if (Math.abs(side[i] - at) < APART) return;
        measure(g);
        side[count] = at;
        slope[count] = b * GroundView.STEP / GroundView.ROW;
        rows[count] = hits;
        near[count] = GroundView.NEAR + from * GroundView.ROW;
        far[count++] = GroundView.NEAR + to * GroundView.ROW;
    }
}
