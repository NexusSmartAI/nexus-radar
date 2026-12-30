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

    // Rings: when, metres and turn until then, the speeds from then on, and until when those are believed.
    private final long[] at = new long[MOST];
    private final double[] way = new double[MOST];
    private final double[] turned = new double[MOST];
    private final double[] speeds = new double[MOST];
    private final double[] turns = new double[MOST];
    private final long[] speedEnds = new long[MOST];
    private final long[] turnEnds = new long[MOST];
    private final boolean[] knowns = new boolean[MOST];
    private int count;
    /** The last news. Without a speed the car has most likely gone on; only nobody relies on it any more. */
    private double metresPerS;
    private boolean known;
    private long speedEnd = Long.MIN_VALUE;
    private double turnPerS;
    private long turnEnd = Long.MIN_VALUE;

    /** @param kmh negative backwards, NaN when not known */
    void speed(long ms, float kmh) {
        known = !Float.isNaN(kmh);
        if (known) {
            metresPerS = kmh / 3.6;
            speedEnd = Math.max(speedEnd, ms + OLD_MS);
        }
        add(ms);
    }

    /** @param degrees in a second, to the right; NaN when not known */
    void turn(long ms, float degrees) {
        turnPerS = Float.isNaN(degrees) ? 0 : Math.toRadians(degrees);
        turnEnd = Math.max(turnEnd, ms + TURN_OLD_MS);
        add(ms);
    }

    private void add(long ms) {
        // An older moment than the last one cannot change what was already used.
        if (count > 0) ms = Math.max(ms, at[(count - 1) % MOST]);
        double w = way(ms);
        double t = turned(ms);
        int i = count++ % MOST;
        at[i] = ms;
        way[i] = w;
        turned[i] = t;
        knowns[i] = known;
        speeds[i] = metresPerS;
        speedEnds[i] = speedEnd;
        turns[i] = turnPerS;
        turnEnds[i] = turnEnd;
    }

    /** The last entry that is not newer, or the oldest one, -1 without any. */
    private int entry(long ms) {
        for (int k = count - 1; k >= Math.max(0, count - MOST); k--) if (at[k % MOST] <= ms) return k % MOST;
        return count == 0 ? -1 : Math.max(0, count - MOST) % MOST;
    }

    private static double since(long from, long ms, long end) {
        return Math.max(0, Math.min(ms, end) - from) / 1000.0;
    }

    /** Metres driven until then, from any beginning. */
    double way(long ms) {
        int i = entry(ms);
        return i < 0 ? 0 : way[i] + speeds[i] * since(at[i], ms, speedEnds[i]);
    }

    /** Radians turned to the right until then, from any beginning. */
    double turned(long ms) {
        int i = entry(ms);
        return i < 0 ? 0 : turned[i] + turns[i] * since(at[i], ms, turnEnds[i]);
    }

    boolean known(long ms) {
        int i = entry(ms);
        return i >= 0 && knowns[i] && ms <= speedEnds[i];
    }

    /** Metres per second at that moment, 0 when not known. */
    double speed(long ms) {
        int i = entry(ms);
        return i >= 0 && knowns[i] && ms <= speedEnds[i] ? speeds[i] : 0;
    }

    /** Radians per second to the right. */
    double turning(long ms) {
        int i = entry(ms);
        return i < 0 || ms > turnEnds[i] ? 0 : turns[i];
    }
}
