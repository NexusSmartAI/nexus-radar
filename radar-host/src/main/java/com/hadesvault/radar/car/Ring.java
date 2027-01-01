/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.core.source.Place;

/**
 * How long ago Radar has looked at each side, as the strength of its blue light: whole after a look, and weaker in steps the older
 * the last answer gets, until only the groove is left. Each step is soft, so it never looks like blinking. It never means that nothing is there. With the usual time between two looks it
 * does not change at all, so a calm road gives a still picture. No Android classes, and no new memory.
 */
final class Ring {
    /** The whole light has so many steps. */
    static final int WHOLE = 4;
    private static final long[] UNTIL_MS = {1200, 1800, 2400, 3000};
    private static final float FILL_MS = 300;

    final int[] steps = new int[CarState.SIDES.length];
    /** What is drawn now: 0 only the groove, 1 the whole light. */
    final float[] shares = new float[CarState.SIDES.length];
    /** A light just changes. */
    boolean moving;
    private long lastMs = Long.MIN_VALUE;

    /** @param answeredMs when the last look gave an answer, 0 for never */
    static int step(long answeredMs, long now) {
        if (answeredMs <= 0) return 0;
        for (int i = 0; i < UNTIL_MS.length; i++) if (now - answeredMs <= UNTIL_MS[i]) return WHOLE - i;
        return 0;
    }

    /** A side that is not watched has no light, whatever was seen there before. */
    static int step(CarState.Side side, long now) {
        return side.watch.watched() ? step(side.answeredMs, now) : 0;
    }

    /** The steps of all sides in one number, to see whether another moment or state would look different. */
    static int steps(CarState state, long now) {
        int all = 0;
        for (Place p : CarState.SIDES) all = all * (WHOLE + 1) + step(state.side(p), now);
        return all;
    }

    void update(CarState state, long now) {
        float more = lastMs == Long.MIN_VALUE ? 1 : Math.max(0, now - lastMs) / FILL_MS;
        lastMs = now;
        moving = false;
        for (Place p : CarState.SIDES) {
            int i = p.ordinal();
            steps[i] = step(state.side(p), now);
            float to = (float) steps[i] / WHOLE;
            shares[i] = to <= shares[i] ? Math.max(to, shares[i] - more) : Math.min(to, shares[i] + more);
            moving |= shares[i] != to;
        }
    }
}
