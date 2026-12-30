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

    private long seen = Long.MIN_VALUE;
    private long sinceUp;

    /** @param alive last sign of life, on any clock @param up time that the player was awake */
    boolean hangs(long alive, long up) {
        if (alive != seen) {
            seen = alive;
            sinceUp = up;
            return false;
        }
        return up - sinceUp > HANGS_MS;
    }
}
