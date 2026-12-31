/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

/**
 * Puts metres on the drawing: true to scale nearly up to the ring, and what is farther away pressed together in the rest, so that it
 * still has its place. It only goes up, so the order of two things is always right.
 */
final class Press {
    /** So much of the room is true to scale. */
    private static final float TRUE = 0.75f;

    private final float metre;
    private final float exact;
    /** How slowly it is pressed, in metres; 0 without. */
    private final float slow;

    /**
     * @param room  in pixels
     * @param metre so many pixels are one metre
     * @param most  so many metres have to fit
     */
    Press(float room, float metre, float most) {
        this.metre = metre;
        float metres = Math.max(0.1f, room / metre);
        if (metres >= most) {
            exact = most;
            slow = 0;
            return;
        }
        exact = metres * TRUE;
        double from = 0.001;
        double to = 1000;
        for (int i = 0; i < 60; i++) {
            double k = (from + to) / 2;
            if (exact + k * Math.log1p((most - exact) / k) < metres) from = k;
            else to = k;
        }
        slow = (float) from;
    }

    /** @param metres 0 or more */
    float pixels(float metres) {
        if (metres <= exact || slow == 0) return metres * metre;
        return (exact + slow * (float) Math.log1p((metres - exact) / slow)) * metre;
    }
}
