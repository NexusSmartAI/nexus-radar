/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

/**
 * Whether the thread of the recorder hangs in the player's own code. Its sign of life is only compared, and the time is
 * counted on a clock that stands still while the player sleeps: after a night all threads are late, and none hangs.
 */
final class HangWatch {
    /** All waiting in the loop is much shorter. */
    static final long HANGS_MS = 6000;
    /** A busy stick has held up the recorder for nearly a minute. A new thread would only wait behind the old one. */
    static final long STICK_MS = 60_000;
    /** Then the driver is told that the stick does not answer, before Radar has been without a picture for much longer than 3 s. */
    static final long SLOW_MS = 2500;
    static final long FIRST_REST_MS = 2000, LONGEST_REST_MS = 60_000;
    /** So often a stick that never answers gets a new thread at once. Each one that is left behind takes some memory. */
    private static final int STICK_TRIES = 5;

    private long seen = Long.MIN_VALUE;
    private long sinceUp;

    /**
     * @param alive last sign of life, on any clock
     * @param up    time that the player was awake
     * @param stick it waits for an answer of the stick
     */
    boolean hangs(long alive, long up, boolean stick) {
        if (alive != seen) {
            seen = alive;
            sinceUp = up;
            return false;
        }
        return up - sinceUp > (stick ? STICK_MS : HANGS_MS);
    }

    /** At the last look the stick had not answered for a while. */
    boolean slow(long up, boolean stick) {
        return stick && up - sinceUp >= SLOW_MS;
    }

    /** The pause before a new thread. It grows for a decoder, which may be broken, so that few threads are left behind. @param before so many in a row */
    static long rest(int before, boolean stick) {
        int grows = stick ? Math.max(0, before - STICK_TRIES) : before;
        return Math.min(LONGEST_REST_MS, FIRST_REST_MS << Math.min(10, grows));
    }
}
