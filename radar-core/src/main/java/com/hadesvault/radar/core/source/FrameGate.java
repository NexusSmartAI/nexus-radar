/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

/**
 * Lets only as many pictures of one source through as the player can carry. The rest is dropped before anything is
 * converted. The longest pause stays far below the time after which a picture counts as frozen. Thread of the source.
 */
final class FrameGate {
    static final long MAX_PAUSE_MS = 400;
    /** Handing over the pictures of one source may use about a third of one processor core. */
    private static final int SHARE = 3;

    private long nextMs = Long.MIN_VALUE;
    private float averageMs;

    /** After true, {@link #finished} must follow. */
    boolean due(long now) {
        return now >= nextMs;
    }

    void finished(long startMs, long endMs, Strain strain) {
        long took = Math.max(0, endMs - startMs);
        averageMs += (took - averageMs) * (took > averageMs ? 0.5f : 0.1f);
        long pause = Math.min(MAX_PAUSE_MS, Math.max(strain.pauseMs, (long) (averageMs * SHARE)));
        nextMs = startMs + pause;
    }
}
