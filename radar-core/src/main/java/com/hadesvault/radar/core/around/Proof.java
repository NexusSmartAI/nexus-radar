/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import com.hadesvault.radar.core.detect.Track;

/**
 * Whether a thing moves while the own car stands. Only the picture itself proves it: boxes and metres of two looks differ
 * although nothing has moved.
 */
final class Proof {
    /** The small grey pictures that the boxes are followed in. */
    private static final int WIDE = 320, HIGH = 180;
    /** Its box has gone aside, or its side has grown, by so many points since the last look and by such a share of itself. */
    private static final double POINTS = 1.8, PART = 0.05;
    /** That in two pictures, one after the other, or so much more of it in one: a bit above the one step of growth that is followed. */
    private static final double AT_ONCE = 2.1;
    /** Still for so long, and it stands again. */
    private static final long STILL_MS = 350;

    private int pictures;
    private long stillMs, beforeMs;

    void clear() {
        pictures = 0;
        stillMs = beforeMs = 0;
    }

    /**
     * One more picture.
     *
     * @param dx way of the middle of its box since the last look, as a share of the picture
     * @param s  its box in that look
     * @param wider so much longer is the side of its box since then, as a share of the picture
     */
    boolean moves(Track t, Spot s, double dx, double dy, double wider, double higher, boolean moves, long ms) {
        if (!t.still) stillMs = 0;
        else if (stillMs == 0) stillMs = beforeMs == 0 ? ms : beforeMs;
        beforeMs = ms;
        double w = s.boxWide * WIDE;
        double h = s.boxHigh * HIGH;
        // Towards the car it hardly leaves its place in the picture, but it gets bigger.
        double far = Math.max(Math.max(Math.abs(dx) * WIDE, Math.abs(dy) * HIGH) / least(Math.max(w, h)),
                Math.max(wider * WIDE / least(w), higher * HIGH / least(h)));
        if (far <= 1) pictures = 0;
        else if (!t.still) pictures++;
        if (moves) return stillMs == 0 || ms - stillMs < STILL_MS;
        return pictures >= (far > AT_ONCE ? 1 : 2);
    }

    private static double least(double side) {
        return Math.max(POINTS, PART * side);
    }
}
