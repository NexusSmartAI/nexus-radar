/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import java.util.function.Supplier;

/**
 * One grey picture on its way from a source to the worker. It belongs to the thread that fills it, and then to its step
 * on the worker. The owner is kept here, so that a source that hangs in the player's own code can hold up only itself: its
 * picture is given up like that of {@link LookStore}. Any thread; nothing here waits, and memory is taken only then.
 */
public final class GreyStore<T> {
    private final Supplier<T> maker;
    private T item;
    private boolean used;
    private boolean filling;
    private long fillingMs;

    public GreyStore(Supplier<T> maker) {
        this.maker = maker;
        item = maker.get();
    }

    /** Whether {@link #fill} would give it now. */
    public synchronized boolean idle(long now) {
        return !used || filling && now - fillingMs > LookStore.STUCK_MS;
    }

    /** Asks for the picture to fill it. {@link #hand} or {@link #free} must follow. @return null when it is in use */
    public synchronized T fill(long now) {
        if (!idle(now)) return null;
        // The thread that hangs keeps the old one, and whatever it does with it later has no effect any more.
        if (used) item = maker.get();
        used = filling = true;
        fillingMs = now;
        return item;
    }

    /** It is filled and goes to the worker. {@link #free} must follow. @return false when it was given up meanwhile */
    public synchronized boolean hand(T mine) {
        if (mine != item) return false;
        filling = false;
        return true;
    }

    /** Nobody needs what is in it any more. */
    public synchronized void free(T mine) {
        if (mine == item) used = filling = false;
    }
}
