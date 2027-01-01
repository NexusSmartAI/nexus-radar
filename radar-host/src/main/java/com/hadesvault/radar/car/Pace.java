/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

/**
 * How soon the next picture may come while something moves: up to 25 in a second, and fewer when each one takes long. They come
 * from one thread, so nearly all of the processor stays for the detector. No Android classes.
 */
public final class Pace {
    /** 25 and 5 pictures a second. */
    public static final long QUICK_MS = 40, SLOW_MS = 200;
    /** One picture, for example the first one with all its parts, says little. */
    private static final float NEW = 0.15f;

    private final long quickMs;
    private float took;
    private boolean any;

    public Pace() {
        this(QUICK_MS);
    }

    /** @param quickMs never sooner than that */
    public Pace(long quickMs) {
        this.quickMs = quickMs;
    }

    /** @param ms that the last picture has taken */
    public void took(long ms) {
        float now = Math.max(0, Math.min(SLOW_MS, ms));
        took = any ? took + (now - took) * NEW : Math.min(now, quickMs);
        any = true;
    }

    /** @param share of the time that the pictures may take: 3 is a third. @return from the begin of one picture to the next, in ms */
    public long next(int share) {
        return Math.max(quickMs, Math.min(SLOW_MS, Math.round(took * share)));
    }
}
