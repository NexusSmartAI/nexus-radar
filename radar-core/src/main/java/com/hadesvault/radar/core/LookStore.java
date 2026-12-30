/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import java.util.function.Supplier;

/**
 * The pictures on their way through the detector. There are two sets of buffers: while the detector works with one, the picture
 * of the view that comes next is made ready in the other, so the detector never waits for a picture to be converted. Each set
 * belongs to one thread at a time: to the source that fills it, then to nobody while it is ready, to the detector, and to the
 * worker that reads the answer. Every change of the owner happens here, under one lock, so no picture is left behind when two
 * threads come at the same moment. Any thread; nothing here waits or allocates.
 */
final class LookStore<T extends LookStore.Item> {
    /** A ready picture is replaced by one that is so much newer; it had to wait longer than expected. */
    static final long NEWER_MS = 150;
    /** A source that needs so long hangs in the player's own code. Its set is given up, so that the other views go on. */
    static final long STUCK_MS = 3000;

    private enum Use { FREE, FILLING, READY, WORKING }

    /** One set of buffers. */
    static class Item {
        private Use use = Use.FREE;
        private Object view;
        private long madeMs;
    }

    private static void set(Item item, Use use) {
        item.use = use;
    }

    private static boolean is(Item item, Use use) {
        return item.use == use;
    }

    private final Supplier<T> maker;
    private T one;
    private T two;
    private T filling;
    private long fillingMs;
    /** Somebody uses the detector. */
    private boolean busy;

    LookStore(Supplier<T> maker) {
        this.maker = maker;
        one = maker.get();
        two = maker.get();
    }

    /** Whether {@link #fill} would take this picture now. */
    synchronized boolean wants(Object view, long madeMs, long now) {
        return filling == null ? place(view, madeMs) != null : now - fillingMs > STUCK_MS;
    }

    /**
     * Asks for buffers for a picture of the view that comes next. {@link #ready} or {@link #drop} must follow.
     *
     * @param madeMs time of the picture
     * @return null when the picture is not needed: a ready one is nearly as new, or both sets are in use
     */
    synchronized T fill(Object view, long madeMs, long now) {
        if (filling != null) {
            if (now - fillingMs <= STUCK_MS) return null;
            // The thread that hangs keeps the old set, and whatever it does with it later has no effect any more.
            if (one == filling) one = maker.get();
            else two = maker.get();
            filling = null;
        }
        T item = place(view, madeMs);
        if (item == null) return null;
        Item i = item;
        i.use = Use.FILLING;
        i.view = view;
        i.madeMs = madeMs;
        filling = item;
        fillingMs = now;
        return item;
    }

    private T place(Object view, long madeMs) {
        T ready = with(Use.READY);
        if (ready == null) return with(Use.FREE);
        // Another view is more important now than the one that was made ready.
        Item r = ready;
        if (r.view != view) return ready;
        return madeMs - r.madeMs >= NEWER_MS ? ready : null;
    }

    private T with(Use use) {
        return is(one, use) ? one : is(two, use) ? two : null;
    }

    synchronized void ready(T item) {
        if (item != filling) return;
        filling = null;
        set(item, Use.READY);
    }

    /** The picture could not be read. */
    synchronized void drop(T item) {
        if (item != filling) return;
        filling = null;
        set(item, Use.FREE);
    }

    /** Whether {@link #start} would give a picture now. */
    synchronized boolean waiting() {
        return !busy && with(Use.READY) != null;
    }

    /** The detector begins with the ready picture. {@link #free} and {@link #over} must follow. @return null when there is none, or the detector is in use */
    synchronized T start() {
        T item = busy ? null : with(Use.READY);
        if (item == null) return null;
        busy = true;
        set(item, Use.WORKING);
        return item;
    }

    /** The detector is needed for something else than a look. @return false when it is in use; after true, {@link #free} must follow */
    synchronized boolean claim() {
        if (busy) return false;
        busy = true;
        return true;
    }

    synchronized void free() {
        busy = false;
    }

    /** Nobody needs this picture or its answer any more. */
    synchronized void over(T item) {
        set(item, Use.FREE);
    }
}
