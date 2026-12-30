/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

/**
 * The way that the own car has gone in the last seconds, from its speed and its turning. Speeds come once a second and late,
 * looks belong to older pictures, so the way between any two moments can be asked. Without a speed the car counts as not
 * moved, and {@link #known} tells it. No memory is taken after the start.
 */
final class OwnWay {
    private static final int MOST = 64;
    /** A speed is believed for so long. */
    static final long OLD_MS = 3000;
    /** A turn is, too, but not much longer than until the next one: a bend ends sooner than a drive. */
    private static final long TURN_OLD_MS = 2000;

    // Rings: when, metres and turn until then, and the speeds from then on.
    private final long[] at = new long[MOST];
    private final double[] way = new double[MOST];
    private final double[] turned = new double[MOST];
    private final double[] speeds = new double[MOST];
    private final double[] turns = new double[MOST];
    private final boolean[] knowns = new boolean[MOST];
    private int count;
    private double metresPerS = Double.NaN;
    private double turnPerS;
    private long turnMs;
    private double lastSpeed;
    private long lastMs;

    /** @param kmh negative backwards, NaN when not known */
    void speed(long ms, float kmh) {
        metresPerS = kmh / 3.6;
        add(ms);
    }

    /** @param degrees in a second, to the right; NaN when not known */
    void turn(long ms, float degrees) {
        turnPerS = Float.isNaN(degrees) ? 0 : Math.toRadians(degrees);
        turnMs = ms;
        add(ms);
    }

    private void add(long ms) {
        double w = count == 0 ? 0 : way(ms);
        double t = count == 0 ? 0 : turned(ms);
        // An older moment than the last one cannot change what was already used.
        if (count > 0 && ms < at[(count - 1) % MOST]) ms = at[(count - 1) % MOST];
        int i = count++ % MOST;
        at[i] = ms;
        way[i] = w;
        turned[i] = t;
        knowns[i] = !Double.isNaN(metresPerS);
        if (knowns[i]) {
            lastSpeed = metresPerS;
            lastMs = ms;
        }
        // Without news the car has most likely gone on; only nobody relies on it any more.
        speeds[i] = ms - lastMs <= OLD_MS ? lastSpeed : 0;
        turns[i] = ms - turnMs <= TURN_OLD_MS ? turnPerS : 0;
    }

    /** The last entry that is not newer, or the oldest one, -1 without any. */
    private int entry(long ms) {
        for (int k = count - 1; k >= Math.max(0, count - MOST); k--) if (at[k % MOST] <= ms) return k % MOST;
        return count == 0 ? -1 : Math.max(0, count - MOST) % MOST;
    }

    private static double since(long from, long ms, long most) {
        return Math.max(0, Math.min(most, ms - from)) / 1000.0;
    }

    /** Metres driven until then, from any beginning. */
    double way(long ms) {
        int i = entry(ms);
        return i < 0 ? 0 : way[i] + speeds[i] * since(at[i], ms, OLD_MS);
    }

    /** Radians turned to the right until then, from any beginning. */
    double turned(long ms) {
        int i = entry(ms);
        return i < 0 ? 0 : turned[i] + turns[i] * since(at[i], ms, TURN_OLD_MS);
    }

    boolean known(long ms) {
        int i = entry(ms);
        return i >= 0 && knowns[i] && ms - at[i] <= OLD_MS;
    }

    /** Metres per second at that moment, 0 when not known. */
    double speed(long ms) {
        return known(ms) ? speeds[entry(ms)] : 0;
    }

    /** Radians per second to the right. */
    double turning(long ms) {
        int i = entry(ms);
        return i < 0 || ms - at[i] > TURN_OLD_MS ? 0 : turns[i];
    }
}
