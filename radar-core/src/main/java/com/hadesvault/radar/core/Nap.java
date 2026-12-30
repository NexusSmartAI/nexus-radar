/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

/**
 * Many players only sleep when the car is switched off, for hours, and the clock of Radar goes on meanwhile. Work that was
 * under way then seems to have taken all that time. Nothing may be learned from such a value.
 */
public final class Nap {
    /** No single picture takes so long, on the slowest player. */
    public static final long SLEPT_MS = 10_000;

    private Nap() {
    }

    /** @param usualMs what this work takes on average @return the time it took, or the usual one when the player has slept */
    public static long took(long startMs, long endMs, float usualMs) {
        long took = Math.max(0, endMs - startMs);
        return took > SLEPT_MS ? (long) usualMs : took;
    }
}
