/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Finds the fastest way. The runs are ordinary looks at real pictures, so nothing is done twice and the detection goes on
 * meanwhile. The first run after a change is not counted, and a way that is clearly slow is left early.
 */
final class WayTrial {
    static final int RUNS = 5;
    /** With so little difference the way with fewer threads wins: the others belong to the pictures and to other apps. */
    private static final float WORTH = 0.85f;
    private static final float HOPELESS = 2f;

    private final List<Way> left;
    private final int[] times = new int[RUNS];
    private Way now;
    private int runs;
    private Way best;
    private int bestMs = Integer.MAX_VALUE;

    /** @param now runs already @param others in the order of the test */
    WayTrial(Way now, List<Way> others) {
        this.now = now;
        left = new ArrayList<>(others);
        left.remove(now);
    }

    /** The way that has to run now; when the trial is over, the best one. */
    Way way() {
        return now;
    }

    boolean over() {
        return now == best && left.isEmpty() && runs < 0;
    }

    Way best() {
        return best;
    }

    int bestMs() {
        return bestMs;
    }

    /** One run is over. @return true when another way must be opened now, see {@link #way} */
    boolean ran(int ms) {
        if (over()) return false;
        if (runs++ == 0) return false; // Warming up.
        times[runs - 2] = ms;
        boolean hopeless = runs == 3 && best != null && Math.min(times[0], times[1]) > HOPELESS * bestMs;
        if (runs <= RUNS && !hopeless) return false;
        if (!hopeless) {
            int middle = middle(times, RUNS);
            // A way with more threads must be clearly faster, one with fewer may be a little slower.
            boolean better = best == null || (now.threads > best.threads ? middle < WORTH * bestMs
                    : now.threads < best.threads ? middle * WORTH < bestMs : middle < bestMs);
            if (better) {
                best = now;
                bestMs = middle;
            }
        }
        return next();
    }

    /** The present way cannot be used. @return always true: another one must be opened */
    boolean failed() {
        if (now == best) {
            // It was measured before, but now it does not open any more.
            best = Way.SAFE;
            bestMs = 0;
        }
        next();
        return true;
    }

    private boolean next() {
        Way before = now;
        if (left.isEmpty()) {
            if (best == null) best = Way.SAFE;
            now = best;
            runs = -1;
        } else {
            now = left.remove(0);
            runs = 0;
        }
        return !now.equals(before);
    }

    static int middle(int[] values, int count) {
        if (count == 0) return 0;
        int[] sorted = Arrays.copyOf(values, count);
        Arrays.sort(sorted);
        return sorted[count / 2];
    }
}
