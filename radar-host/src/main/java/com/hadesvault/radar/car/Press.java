/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

/**
 * Puts metres on the drawing: near the own car true to scale, farther away more and more pressed together, so that what is near is
 * clear and what is far still has its place. It only goes up, so the order of two things is always right.
 */
final class Press {
    /** Units of the drawing for one metre: the own car, 4.2 m long, is 288 units long. */
    static final float METRE = 68.6f;
    /** So much of the room at most is true to scale. */
    private static final float TRUE = 0.45f;

    private final float exact;
    /** How slowly it is pressed, in metres; 0 without. */
    private final float slow;

    /**
     * @param exact so many metres are true to scale, less where there is little room
     * @param most  so many metres have to fit
     * @param room  into so many units
     */
    Press(float exact, float most, float room) {
        float metres = Math.max(0.1f, room / METRE);
        if (metres >= most) {
            this.exact = most;
            slow = 0;
            return;
        }
        this.exact = Math.min(exact, metres * TRUE);
        double from = 0.001;
        double to = 1000;
        for (int i = 0; i < 60; i++) {
            double k = (from + to) / 2;
            if (this.exact + k * Math.log1p((most - this.exact) / k) < metres) from = k;
            else to = k;
        }
        slow = (float) from;
    }

    /** @param metres 0 or more */
    float units(float metres) {
        if (metres <= exact || slow == 0) return metres * METRE;
        return (exact + slow * (float) Math.log1p((metres - exact) / slow)) * METRE;
    }
}
