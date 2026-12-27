package com.hadesvault.radar.core.source;

import com.hadesvault.radar.core.StallWatch;

/** Limits the detection to what the processor can do, and leaves it time for other apps. */
public final class RateControl {
    /** Never more than about 12 pictures in a second. */
    public static final long MIN_INTERVAL_MS = 80;
    /** Share of the time that detection may use. */
    private static final float DUTY = 0.6f;
    /** Resting must not look like a stall, see {@link StallWatch}. */
    private static final long MAX_REST_MS = 250;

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
        // Together with the detection itself a rest must stay below the stall limit.
        rest = Math.min(rest, Math.max(20, StallWatch.LIMIT_MS - 100 - (long) averageMs));
        nextMs = Math.max(startMs + MIN_INTERVAL_MS, endMs + rest);
    }

    /** Average time for one picture in ms, 0 before the first. */
    public synchronized long averageMs() {
        return Math.round(averageMs);
    }
}
