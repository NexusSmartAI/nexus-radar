/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import com.hadesvault.radar.core.Nap;

/**
 * Lets only as many pictures of one source through as the player can carry. The rest is dropped before anything is
 * converted. The longest pause stays far below the time after which a picture counts as frozen. Thread of the source.
 */
final class FrameGate {
    static final long MAX_PAUSE_MS = 400;
    /** Handing over the pictures of one source may use about a third of one processor core. */
    private static final int SHARE = 3;

    /** The source already gives few pictures, and looking at one costs nothing until it is used. */
    private final boolean all;
    private long nextMs = Long.MIN_VALUE;
    /** Before this the heat or the memory of the player forbids every picture. */
    private long strainMs = Long.MIN_VALUE;
    private float averageMs;

    FrameGate() {
        this(false);
    }

    FrameGate(boolean all) {
        this.all = all;
    }

    /** After true, {@link #finished} must follow. */
    boolean due(long now) {
        return now >= nextMs;
    }

    /**
     * The same for a picture that the detector waits for: then the work of the last ones is no reason to leave it out. Else the
     * detector would have nothing to do while the view that matters most is closed.
     */
    boolean due(long now, boolean wanted) {
        return now >= nextMs || wanted && now >= strainMs;
    }

    void finished(long startMs, long endMs, Strain strain) {
        long took = Nap.took(startMs, endMs, averageMs);
        averageMs += (took - averageMs) * (took > averageMs ? 0.5f : 0.1f);
        long least = all && strain == Strain.NONE ? 0 : strain.pauseMs;
        long pause = Math.min(MAX_PAUSE_MS, Math.max(least, (long) (averageMs * SHARE)));
        nextMs = startMs + pause;
        strainMs = startMs + Math.min(MAX_PAUSE_MS, least);
    }
}
