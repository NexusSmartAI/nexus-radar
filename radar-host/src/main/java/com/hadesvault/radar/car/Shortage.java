/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import java.util.function.Supplier;

/**
 * What to do when there is no memory for a picture: the process goes on without it, frees what it can make again, and tries it
 * once more after a while. {@link #make} is for any thread, the rest for the one that draws. No Android classes.
 */
public final class Shortage {
    static final long PAUSE_MS = 10_000;

    private volatile boolean met;
    private boolean paused;
    private long untilMs;

    /** @param maker makes one bitmap and nothing else. @return null when there is no memory for it */
    public <T> T make(Supplier<T> maker) {
        T made = null;
        try {
            made = maker.get();
        } catch (OutOfMemoryError e) {
            // Below.
        }
        if (made == null) met = true;
        return made;
    }

    /** @return true once after memory was missing: free all that can be made again */
    public boolean begins(long now) {
        if (!met) return false;
        met = false;
        paused = true;
        untilMs = now + PAUSE_MS;
        return true;
    }

    /** Make no pictures now. */
    public boolean lasts(long now) {
        if (paused && now >= untilMs) paused = false;
        return met || paused;
    }
}
