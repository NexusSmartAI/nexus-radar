/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

/** Turns GPS answers into a speed that can be trusted, or into "unknown". Not thread-safe. */
final class SpeedFilter {
    /** Below this the middle of three values is used, because the speed of a standing car jumps. km/h. */
    private static final float SLOW = 8;
    private static final long NEVER = Long.MIN_VALUE;

    private final float[] last = new float[3];
    private int count;
    private long lastMs = NEVER;
    private boolean doubted;
    private boolean took;
    private float kmh = Float.NaN;

    /**
     * @param speed      metres per second, NaN when this position has none
     * @param speedError metres per second, NaN when not known
     * @param radius     accuracy of the position in metres, NaN when not known
     * @param atMs       when it was measured, on the same clock as now
     */
    float position(float speed, float speedError, float radius, long atMs, long now) {
        took = false;
        if (now - atMs > Thresholds.SPEED_OLD_MS || atMs <= lastMs) return speed(now);
        float v = speed * 3.6f;
        if (!(v >= 0 && v < Thresholds.ANY) || speedError * 3.6f > Thresholds.SPEED_MAX_ERROR
                || radius > Thresholds.SPEED_MAX_RADIUS) return speed(now);
        if (lastMs != NEVER && atMs - lastMs > Thresholds.SPEED_OLD_MS) clear();
        if (count > 0 && !doubted) {
            float seconds = Math.max(1, (atMs - lastMs) / 1000f);
            if (Math.abs(v - last[(count - 1) % 3]) > Thresholds.SPEED_MAX_JUMP * seconds) {
                doubted = true; // Believed when the next one says the same.
                return speed(now);
            }
        }
        doubted = false;
        took = true;
        last[count % 3] = v;
        count = count == Integer.MAX_VALUE ? 3 : count + 1;
        lastMs = atMs;
        kmh = v;
        if (count >= 3) {
            float middle = Math.max(Math.min(last[0], last[1]), Math.min(Math.max(last[0], last[1]), last[2]));
            if (middle < SLOW) kmh = middle;
        }
        return speed(now);
    }

    /** Whether the last position was good. What else a refused one says, its course for example, is not used either. */
    boolean took() {
        return took;
    }

    /** km/h, or NaN when there was no good answer for a while. */
    float speed(long now) {
        return lastMs == NEVER || now - lastMs > Thresholds.SPEED_OLD_MS ? Float.NaN : kmh;
    }

    void clear() {
        count = 0;
        lastMs = NEVER;
        doubted = false;
        kmh = Float.NaN;
    }
}
