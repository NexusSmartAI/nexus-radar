/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

/**
 * Whether the own car stands, from the small grey pictures of all views: then the edges of houses, kerbs and lines stay where they
 * are in most views, whatever drives past in the others. It only ever says "stands" or nothing: rain, lamps and traffic can
 * hide a standstill. It is used for the places in {@link Around} only, never for alerts or for the order of the looks. One
 * thread only; no memory is taken after the start.
 */
public final class OwnStill {
    /** Cells of 4x4 points of the picture of 320x180. */
    private static final int WIDTH = 320, STEP = 4, W = 80, H = 44;
    /** So many pictures of each view are kept, at least so far apart, or fast pictures would leave none that is old enough. */
    private static final int KEPT = 6;
    private static final long APART_MS = 120;
    /** The new one is compared with one that is so old. */
    private static final long LEAST_MS = 350, MOST_MS = 900;
    /** Points of a cell that are added, the difference between neighbours that is an edge, and the change that counts there. */
    private static final int POINTS = 8, EDGE = 6 * POINTS, CHANGE = 4 * POINTS;
    /** A view with fewer of them says nothing: fog, a wall or the dark look the same from a car that drives. */
    private static final int LEAST_EDGES = 120;
    /** Share of the edges that have changed: below the first the view is calm, above the second it is not. */
    private static final double CALM = 0.06, MOVES = 0.10;
    /** So many answers for each view one after the other; a doubt weighs more. */
    private static final int LOOKS = 3, DOUBT = 4;
    private static final double NOTHING = 9;

    private final short[][][] cells;
    private final long[][] at;
    private final int[] count;
    private final double[] share;
    private final long[] shareMs;
    /** Views that have given a picture. */
    private int views;
    private int calm;
    private boolean stands;

    /** @param views numbers of the views go from 0 to this */
    public OwnStill(int views) {
        cells = new short[views][KEPT][W * H];
        at = new long[views][KEPT];
        count = new int[views];
        share = new double[views];
        shareMs = new long[views];
    }

    /**
     * One more picture of a view. None of a frozen source may come here: it would look like a standing car.
     *
     * @param grey 320x180, not kept
     * @param ms   when it was taken
     * @return the pictures say that the own car stands; false: they say nothing
     */
    public boolean look(int view, byte[] grey, long ms) {
        int newest = (count[view] + KEPT - 1) % KEPT;
        if (count[view] > 0 && ms < at[view][newest]) {
            // Another recording, or another clock.
            count[view] = 0;
            shareMs[view] = 0;
        }
        if (count[view] > 0 && ms - at[view][newest] < APART_MS) return stands;
        short[] now = cells[view][count[view] % KEPT];
        read(grey, now);
        // Not one point is different: that is a source that hangs, not a car that stands.
        if (count[view] > 0 && same(now, cells[view][newest])) return decide(ms);
        at[view][count[view] % KEPT] = ms;
        if (count[view] == 0) views = Math.max(views, using(view));
        // From here on only the place in the ring counts, and whether it is full.
        count[view] = count[view] + 1 >= 2 * KEPT ? KEPT : count[view] + 1;
        short[] old = old(view, ms);
        if (old != null) {
            share[view] = changed(now, old);
            shareMs[view] = ms;
        }
        return decide(ms);
    }

    private int using(int one) {
        int n = 0;
        for (int v = 0; v < count.length; v++) if (v == one || count[v] > 0) n++;
        return n;
    }

    private short[] old(int view, long ms) {
        for (int k = 2; k <= Math.min(KEPT, count[view]); k++) {
            int i = (count[view] + KEPT - k) % KEPT;
            long age = ms - at[view][i];
            if (age >= LEAST_MS) return age <= MOST_MS ? cells[view][i] : null;
        }
        return null;
    }

    private static void read(byte[] grey, short[] to) {
        for (int y = 0, i = 0; y < H; y++) {
            for (int x = 0; x < W; x++, i++) {
                int p = y * STEP * WIDTH + x * STEP;
                int q = p + 2 * WIDTH;
                to[i] = (short) ((grey[p] & 255) + (grey[p + 1] & 255) + (grey[p + 2] & 255) + (grey[p + 3] & 255)
                        + (grey[q] & 255) + (grey[q + 1] & 255) + (grey[q + 2] & 255) + (grey[q + 3] & 255));
            }
        }
    }

    private static boolean same(short[] a, short[] b) {
        for (int i = 0; i < a.length; i++) if (a[i] != b[i]) return false;
        return true;
    }

    private static double changed(short[] now, short[] old) {
        int edges = 0;
        int changed = 0;
        for (int y = 0; y < H - 1; y++) {
            for (int x = 0, i = y * W; x < W - 1; x++, i++) {
                int e = Math.max(edge(now, i), edge(old, i));
                if (e <= EDGE) continue;
                edges++;
                int d = Math.abs(now[i] - old[i]);
                if (d > CHANGE && 2 * d > e) changed++;
            }
        }
        return edges < LEAST_EDGES ? NOTHING : changed / (double) edges;
    }

    private static int edge(short[] c, int i) {
        return Math.max(Math.abs(c[i + 1] - c[i]), Math.abs(c[i + W] - c[i]));
    }

    /** The second calmest view decides, so two must agree. */
    private boolean decide(long ms) {
        double first = NOTHING;
        double second = NOTHING;
        for (int v = 0; v < share.length; v++) {
            double s = shareMs[v] == 0 || ms - shareMs[v] > MOST_MS ? NOTHING : share[v];
            if (s < first) {
                second = first;
                first = s;
            } else if (s < second) second = s;
        }
        int most = LOOKS * views;
        if (second < CALM) calm = Math.min(most, calm + 1);
        else if (second > MOVES) calm = Math.max(0, calm - DOUBT);
        if (calm >= most) stands = true;
        else if (calm < views) stands = false;
        return stands;
    }
}
