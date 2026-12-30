/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.car;

import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.feature.Thresholds;
import com.hadesvault.radar.core.source.Place;

import java.util.Arrays;

/**
 * Finds the {@link Situation} from the speed, from what the car says about reversing, and from the vehicles that the looks have
 * found close to the car. All limits are first values that were not tuned in traffic yet. It decides only the order of the
 * looks, so a wrong answer leaves no view out. Any thread.
 */
public final class SituationWatch {
    /** Heavy traffic: slower than this for so long. */
    static final float SLOW_KMH = 20;
    static final long SLOW_MS = 20_000;
    /** It ends when the car is faster than this for so long. */
    static final float FREE_KMH = 30;
    static final long FREE_MS = 10_000;
    private static final int SIDES = 2;
    /** A view is looked at every second or two, and the detector misses a vehicle now and then. */
    static final long CLOSE_MS = 6000;
    /** Standing for so long is no red light any more. */
    static final long PARKED_MS = 60_000;
    /** The same with vehicles around it: a queue, or a car park. */
    static final long PARKED_BETWEEN_MS = 300_000;
    /** GPS has short gaps. Without a speed for longer it is a normal road. */
    static final long UNKNOWN_MS = 10_000;
    /** A stop in traffic, and how long the way ahead comes first after it. */
    static final long STOP_MS = 2000, AHEAD_MS = 3000;
    private static final long NEVER = Long.MIN_VALUE / 2;

    private float kmh = Float.NaN;
    private boolean standing;
    private boolean reversing;
    /** When a vehicle was last found close to each side. */
    private final long[] close = new long[Place.values().length];
    /** Since when; NEVER: it is not so. */
    private long slowMs = NEVER, freeMs = NEVER, standsMs = NEVER, unknownMs = NEVER;
    private long movedOffMs = NEVER;
    private boolean heavy;

    public SituationWatch() {
        Arrays.fill(close, NEVER);
    }

    /** @param reversing said by the car or by the driver */
    public synchronized void motion(Motion m, boolean reversing, long now) {
        this.reversing = reversing;
        look(now);
        if (!m.known()) {
            kmh = Float.NaN;
            if (unknownMs == NEVER) unknownMs = now;
            return;
        }
        kmh = m.kmh;
        unknownMs = NEVER;
        if (kmh >= SLOW_KMH) slowMs = NEVER;
        else if (slowMs == NEVER) slowMs = now;
        if (kmh <= FREE_KMH) freeMs = NEVER;
        else if (freeMs == NEVER) freeMs = now;
        boolean stands = kmh <= Thresholds.STANDING_MAX;
        if (standing && !stands && now - standsMs >= STOP_MS) movedOffMs = now;
        if (!stands) standsMs = NEVER;
        else if (!standing) standsMs = now;
        standing = stands;
    }

    /** A look has found a vehicle close to this side. */
    public synchronized void close(Place side, long now) {
        close[side.ordinal()] = now;
    }

    public synchronized Situation now(long now) {
        look(now);
        if (reversing) return Situation.REVERSING;
        if (unknownMs != NEVER && now - unknownMs >= UNKNOWN_MS) return Situation.NORMAL;
        if (standsMs != NEVER && now - standsMs >= (heavy ? PARKED_BETWEEN_MS : PARKED_MS)) return Situation.PARKED;
        return heavy ? Situation.HEAVY_TRAFFIC : Situation.NORMAL;
    }

    /** The car has just moved off after a stop in heavy traffic: for a moment the way ahead matters most. */
    public synchronized boolean movesOff(long now) {
        return heavy && !reversing && !standing && now - movedOffMs < AHEAD_MS;
    }

    private void look(long now) {
        if (unknownMs != NEVER && now - unknownMs >= UNKNOWN_MS) {
            // Nothing from before counts any more.
            heavy = standing = false;
            slowMs = freeMs = standsMs = NEVER;
        }
        if (heavy) {
            heavy = freeMs == NEVER || now - freeMs < FREE_MS;
        } else if (slowMs != NEVER && now - slowMs >= SLOW_MS) {
            int sides = 0;
            for (Place p : OUTER) if (now - close[p.ordinal()] <= CLOSE_MS) sides++;
            heavy = sides >= SIDES;
        }
    }

    private static final Place[] OUTER = {Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT};
}
