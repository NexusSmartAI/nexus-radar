/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

/** How fast the own car turns, from one course of GPS to the next. */
final class Course {
    /** Slower than this the course of GPS is not reliable. */
    static final float LEAST_KMH = 8;
    /** Two courses with less time between them say nothing, and with more time nobody knows what was between them. */
    private static final long LEAST_MS = 300, MOST_MS = 3500;
    /** No car turns faster on a road, in degrees per second: it was a fault. */
    private static final float MOST = 60;

    private float last = Float.NaN;
    private long lastMs;
    private boolean lastBack;

    /**
     * @param bearing in degrees clockwise from north, NaN when not known. Backwards it is the way of the car, not of its front
     * @param kmh     without a sign, NaN when not known
     * @param ms      when it was measured, not when it came
     * @return degrees in a second, to the right; NaN when not known
     */
    float turn(float bearing, float kmh, boolean back, long ms) {
        if (Float.isNaN(bearing) || !(kmh >= LEAST_KMH)) {
            last = Float.NaN;
            return Float.NaN;
        }
        long passed = ms - lastMs;
        float d = (bearing - last) % 360;
        d = d > 180 ? d - 360 : d < -180 ? d + 360 : d;
        // After a change between forward and backward both courses belong to different ends of the car.
        float turn = passed < LEAST_MS || passed > MOST_MS || back != lastBack ? Float.NaN : d * 1000 / passed;
        if (passed >= 0 && passed < LEAST_MS && back == lastBack && !Float.isNaN(last)) return Float.NaN;
        last = bearing;
        lastMs = ms;
        lastBack = back;
        return Math.abs(turn) <= MOST ? turn : Float.NaN;
    }
}
