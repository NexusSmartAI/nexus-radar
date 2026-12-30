/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import java.util.Arrays;

/**
 * Whether the answers of the detector for one view come so late that they are of no use. One stall says nothing: only when the
 * usual gap is too long, or nothing has come for very long, the view counts as not watched, and that ends with the first answer
 * that comes in time. Each gap is compared with what was planned for the view then, so a view that gets few looks by plan is not
 * blamed for it. Any thread.
 */
final class AnswerWatch {
    private static final int LAST = 5;
    /** With fewer gaps nobody knows what is usual. */
    private static final int LEAST = 3;
    /** So long after an answer has ceased to be of use, the wait for the next one counts at once. */
    static final long STALL_MS = 1500;
    /** So a long stop of the pictures is no pace. */
    private static final long MOST_MS = 20_000;

    private final long[] gaps = new long[LAST];
    /** The same as shares of the longest gap that is not too late. */
    private final float[] shares = new float[LAST];
    private final long[] sortedGaps = new long[LAST];
    private final float[] sortedShares = new float[LAST];
    private int count;
    private int at;
    private long lastMs;
    private boolean any;
    private long gapMs;
    private boolean slow;

    /**
     * @param usefulMs an answer for this view is of use for so long, see LookPlan
     * @param lateMs   the usual gap may be so long
     */
    synchronized void answer(long now, long usefulMs, long lateMs) {
        if (any) {
            gaps[at] = Math.min(MOST_MS, now - lastMs);
            shares[at] = (float) gaps[at] / lateMs;
            boolean late = gaps[at] > usefulMs;
            at = (at + 1) % LAST;
            count = Math.min(LAST, count + 1);
            System.arraycopy(gaps, 0, sortedGaps, 0, count);
            System.arraycopy(shares, 0, sortedShares, 0, count);
            Arrays.sort(sortedGaps, 0, count);
            Arrays.sort(sortedShares, 0, count);
            gapMs = sortedGaps[(count - 1) / 2];
            slow = late && count >= LEAST && sortedShares[(count - 1) / 2] > 1;
        }
        any = true;
        lastMs = now;
    }

    /** The view was left out by plan and has its turns again: the time without answers was no fault. */
    synchronized void again() {
        any = slow = false;
        count = at = 0;
        gapMs = 0;
    }

    synchronized boolean tooSlow(long now, long usefulMs) {
        return any && (slow || now - lastMs > usefulMs + STALL_MS);
    }

    /** The usual time between two answers, 0 when not known. */
    synchronized long gapMs() {
        return gapMs;
    }
}
