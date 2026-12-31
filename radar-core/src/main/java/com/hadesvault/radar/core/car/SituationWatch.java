/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.car;

import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.feature.Thresholds;

/**
 * Finds the {@link Situation} from the speed and from what the car says about reversing. The limit is 20 km/h, with some room so
 * that it does not change all the time in traffic of that speed. It decides only the order of the looks, so a wrong answer
 * leaves no view out. Any thread.
 */
public final class SituationWatch {
    /** Fast from this speed on, after so long, and slow at once below the other one: slow is where every side matters. */
    static final float UP_KMH = 22, DOWN_KMH = 17;
    static final long UP_MS = 1000;
    /** Standing for so long is no queue any more. */
    static final long PARKED_MS = 300_000;
    /** A stop, and how long the way ahead comes first after it. */
    static final long STOP_MS = 2000, AHEAD_MS = 3000;
    private static final long NEVER = Long.MIN_VALUE / 2;

    private boolean known;
    private boolean fast;
    private boolean standing;
    private boolean reversing;
    /** Since when; NEVER: it is not so. */
    private long upMs = NEVER, standsMs = NEVER;
    private long movedOffMs = NEVER;

    /** @param reversing said by the car or by the driver */
    public synchronized void motion(Motion m, boolean reversing, long now) {
        this.reversing = reversing;
        look(now);
        known = m.known();
        if (!known) {
            // Nothing from before counts any more.
            fast = standing = false;
            upMs = standsMs = movedOffMs = NEVER;
            return;
        }
        if (m.kmh < DOWN_KMH) fast = false;
        if (m.kmh < UP_KMH) upMs = NEVER;
        else if (upMs == NEVER) upMs = now;
        boolean stands = m.kmh <= Thresholds.STANDING_MAX;
        if (standing && !stands && now - standsMs >= STOP_MS) movedOffMs = now;
        if (!stands) standsMs = NEVER;
        else if (!standing) standsMs = now;
        standing = stands;
    }

    public synchronized Situation now(long now) {
        look(now);
        if (reversing) return Situation.REVERSING;
        if (!known) return Situation.ALL_ROUND;
        if (standing && now - standsMs >= PARKED_MS) return Situation.PARKED;
        return fast ? Situation.FAST : Situation.ALL_ROUND;
    }

    /** The car has just moved off after a stop: for a moment the way ahead matters most. */
    public synchronized boolean movesOff(long now) {
        return !fast && !reversing && !standing && now - movedOffMs < AHEAD_MS;
    }

    private void look(long now) {
        if (upMs != NEVER && now - upMs >= UP_MS) fast = true;
    }
}
