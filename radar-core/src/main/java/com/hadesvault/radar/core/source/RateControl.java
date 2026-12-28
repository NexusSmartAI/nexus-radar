/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import com.hadesvault.radar.core.StallWatch;

/** Limits the detection to what the processor can do, and leaves it time for other apps. */
public final class RateControl {
    /** Never more than about 12 pictures in a second. */
    public static final long MIN_INTERVAL_MS = 80;
    /** Share of the time that detection may use. */
    private static final float DUTY = 0.6f;
    /** A slower detection than this is of no use anyway. */
    private static final long MAX_REST_MS = 1500;

    private float averageMs;
    private boolean measured;
    private long nextMs = Long.MIN_VALUE;

    public synchronized boolean due(long now) {
        return now >= nextMs;
    }

    public synchronized void finished(long startMs, long endMs) {
        long took = Math.max(0, endMs - startMs);
        // React to getting slower at once and to getting faster slowly.
        if (!measured) averageMs = took;
        else averageMs += (took - averageMs) * (took > averageMs ? 0.5f : 0.1f);
        measured = true;
        long rest = Math.min(MAX_REST_MS, (long) (averageMs / DUTY - averageMs));
        nextMs = Math.max(startMs + MIN_INTERVAL_MS, endMs + rest);
    }

    /** Working and resting together never take so long, so after this time without an answer something is wrong. */
    public synchronized long stallMs() {
        return Math.max(StallWatch.LIMIT_MS, (long) (averageMs * 2.5f) + 200);
    }

    /** Average time for one picture in ms, 0 before the first. */
    public synchronized long averageMs() {
        return Math.round(averageMs);
    }
}
