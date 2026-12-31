/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Looks for a faster way than the present one. The runs are ordinary looks at real pictures, so nothing is done twice and the
 * detection goes on meanwhile. The player is busy at one time and calm at another, so two ways are never measured one after the
 * other but in turns, some looks each, and only looks from the same time are compared. The first run after each change is not
 * counted. A new way must be clearly faster, and what has won must win once more against the way from before.
 */
final class WayTrial {
    /** Counted looks before the other way has its turn, and turns of each. */
    static final int BLOCK = 5, ROUNDS = 3;
    /** So much of the time may be left at the most, else the change is not worth it. */
    static final float WORTH = 0.85f;
    /** For two ways that are nearly the same: a smaller gain is enough, but it takes more turns to see it. */
    static final int NEAR_ROUNDS = 5;
    static final float NEAR_WORTH = 0.95f;
    /** A way that needs so much more after one round, or two, is left early. */
    private static final float HOPELESS = 1.3f, NO_GAIN = 1f;
    /** When the known way itself changes so much between two rounds, the player does something else, and it begins again. */
    private static final float UNSTEADY = 1.5f;
    private static final int MOST_RESTARTS = 2;

    private final Way first;
    private final List<Way> left;
    private Way best;
    /** Compared with the best one now; null when the trial is over. */
    private Way other;
    private boolean proof;
    /** The other one has its turn. */
    private boolean turn;
    private int round;
    /** In this turn; the first one is not counted. */
    private int runs;
    private int restarts;
    private boolean gaveUp;
    private final int[] bestTimes = new int[BLOCK * NEAR_ROUNDS];
    private final int[] otherTimes = new int[BLOCK * NEAR_ROUNDS];
    private int bestMs;

    /** @param now runs already @param others in the order of the test */
    WayTrial(Way now, List<Way> others) {
        first = best = now;
        left = new ArrayList<>(others);
        left.remove(now);
        next();
    }

    /** The way that has to run now; when the trial is over, the best one. */
    Way way() {
        return turn && other != null ? other : best;
    }

    boolean over() {
        return other == null;
    }

    /** It ended without a result, because the player was too restless. */
    boolean gaveUp() {
        return gaveUp;
    }

    Way best() {
        return best;
    }

    /** Usual time of the best one, 0 when not known. */
    int bestMs() {
        return bestMs;
    }

    /** One run is over. @return true when another way must be opened now, see {@link #way} */
    boolean ran(int ms) {
        if (over()) return false;
        if (runs++ == 0) return false; // Warming up.
        (turn ? otherTimes : bestTimes)[round * BLOCK + runs - 2] = ms;
        if (runs <= BLOCK) return false;
        Way before = way();
        runs = 0;
        if (!turn) {
            bestMs = middle(bestTimes, round * BLOCK, BLOCK);
            if (round > 0 && unsteady(middle(bestTimes, (round - 1) * BLOCK, BLOCK), bestMs)) again();
            else turn = true;
        } else {
            turn = false;
            round++;
            judge();
        }
        return !way().equals(before);
    }

    private static boolean unsteady(int a, int b) {
        return Math.max(a, b) > UNSTEADY * Math.max(1, Math.min(a, b));
    }

    private void again() {
        round = 0;
        if (++restarts <= MOST_RESTARTS) return;
        gaveUp = true;
        best = first;
        other = null;
    }

    private void judge() {
        float share = share(round * BLOCK);
        boolean near = best.nearly(other);
        int rounds = near ? NEAR_ROUNDS : ROUNDS;
        if (round < rounds && share <= (round == 1 ? HOPELESS : NO_GAIN)) return;
        boolean won = round == rounds && share <= (near ? NEAR_WORTH : WORTH);
        if (proof) {
            // The best one was the first way again here, and the winner the other one.
            if (won) take();
            other = null;
            return;
        }
        if (won) take();
        next();
    }

    private void take() {
        best = other;
        bestMs = middle(otherTimes, 0, round * BLOCK);
    }

    /** The middle one of all pairs: time of the other way as a share of the time of the best one just before it. */
    private float share(int count) {
        float[] all = new float[count];
        for (int i = 0; i < count; i++) all[i] = (float) otherTimes[i] / Math.max(1, bestTimes[i]);
        Arrays.sort(all);
        return all[count / 2];
    }

    private void next() {
        round = runs = 0;
        turn = false;
        if (!left.isEmpty()) {
            other = left.remove(0);
        } else if (!proof && !best.equals(first)) {
            proof = true;
            other = best;
            best = first;
        } else {
            other = null;
        }
    }

    /** Something came in between, and the looks before and after it do not belong together. Another way can be next, see {@link #way}. */
    void interrupted() {
        round = runs = 0;
        turn = false;
    }

    /** The present way cannot be used. @return always true: another one must be opened */
    boolean failed() {
        if (turn) {
            next();
        } else {
            // It was measured before, but now it does not open any more.
            best = best.equals(first) ? Way.SAFE : first;
            bestMs = 0;
            other = null;
        }
        return true;
    }

    static int middle(int[] values, int from, int count) {
        if (count == 0) return 0;
        int[] sorted = Arrays.copyOfRange(values, from, from + count);
        Arrays.sort(sorted);
        return sorted[count / 2];
    }
}
