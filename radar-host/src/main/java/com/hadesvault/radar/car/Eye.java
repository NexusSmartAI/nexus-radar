/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

/**
 * Looks at the road from behind and above: turns metres on the ground into pixels. x is to the right of the middle of the own car, y
 * ahead of it and z above the ground. Everything in the drawing goes through here last, so all places stay in metres until then.
 * No Android classes, and no memory.
 */
final class Eye {
    /** Degrees below the horizon, and metres to the middle of the own car. */
    private static final float TILT = 34, AWAY = 40;
    private static final float SIN = (float) Math.sin(Math.toRadians(TILT)), COS = (float) Math.cos(Math.toRadians(TILT));
    /** Farther away nothing is drawn. */
    private static final float END = 60;
    /** Where it stands: behind the own car and so high. */
    static final float BACK = -AWAY * COS, HIGH = AWAY * SIN;

    /** Of the middle of the own car, on the ground. */
    final float x, y;
    private final float focus;

    /**
     * @param middle where the middle of the road is, in pixels
     * @param top    the upper edge, where the ground is so many metres ahead
     * @param wide   no more pixels for a metre at the own car
     */
    Eye(float middle, float top, float bottom, float ahead, float behind, float wide) {
        float up = rise(ahead);
        float down = rise(behind);
        focus = Math.min((bottom - top) / (up - down), wide * AWAY);
        x = middle;
        y = (top + bottom + focus * (up + down)) / 2;
    }

    private static float rise(float y) {
        return y * SIN / (AWAY + y * COS);
    }

    private static float deep(float y, float z) {
        return AWAY + y * COS - z * SIN;
    }

    float x(float x, float y, float z) {
        return this.x + focus * x / deep(y, z);
    }

    float y(float y, float z) {
        return this.y - focus * (y * SIN + z * COS) / deep(y, z);
    }

    /** Pixels of one metre there. */
    float metre(float y) {
        return focus / deep(y, 0);
    }

    /** How many metres ahead the ground is in this row of pixels. */
    float ground(float row) {
        float t = (y - row) / focus;
        float y = t * AWAY / Math.max(1e-3f, SIN - t * COS);
        return SIN - t * COS <= 0 || y > END ? END : y;
    }
}
