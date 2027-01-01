/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * The thread that draws into the surface of another app. It has its own thread because a surface whose owner takes no
 * pictures can block the drawing for as long as that owner likes; this must never stop Radar. No Android classes.
 */
final class DrawLoop implements Runnable {
    interface Target {
        /** @return false when the surface cannot be used any more */
        boolean draw();

        /** At least so long from the begin of the last picture to the next one. */
        default long pauseMs() {
            return 0;
        }

        /** Called once, never during draw(). */
        void release();

        /** Radar gives the target up because draw() failed. Called before release(). */
        void failed();
    }

    private static final long STUCK_MS = 1000;

    private final Object lock = new Object();
    private final LongSupplier clock;
    private final long intervalMs;
    private final Runnable end;
    // Guarded by lock.
    private Target current;
    private Target next;
    private boolean dirty;
    private boolean atOnce;
    private boolean closed;
    private boolean ended;
    private boolean drawing;
    private long since;
    private long pauseMs;

    /** @param end called on this thread after the last release, before awaitEnd returns */
    DrawLoop(long intervalMs, LongSupplier clock, Runnable end) {
        this.intervalMs = intervalMs;
        this.clock = clock;
        this.end = end;
    }

    /** Draws into this target from now on. @return false when the loop is closed or hangs; the target stays the caller's */
    boolean put(Target t) {
        Target unused;
        synchronized (lock) {
            if (closed || drawing && clock.getAsLong() - since > STUCK_MS) return false;
            unused = next;
            next = t;
            lock.notifyAll();
        }
        if (unused != null) unused.release();
        return true;
    }

    /** Waits until this target is not drawn any more, because a newer one has taken its place or the loop has ended. */
    boolean awaitGone(Predicate<Target> which, long ms) {
        long until = System.nanoTime() + ms * 1_000_000;
        synchronized (lock) {
            try {
                while (current != null && which.test(current) || next != null && which.test(next)) {
                    long left = (until - System.nanoTime()) / 1_000_000;
                    if (left <= 0) return false;
                    lock.wait(left);
                }
                return true;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
    }

    /** Something has changed. */
    void dirty() {
        dirty(false);
    }

    /** @param atOnce it does not wait for the pause of the target, only for the interval */
    void dirty(boolean atOnce) {
        synchronized (lock) {
            dirty = true;
            this.atOnce |= atOnce;
            lock.notifyAll();
        }
    }

    /** Ends soon, or as soon as a hanging surface lets go. */
    void shut() {
        synchronized (lock) {
            closed = true;
            lock.notifyAll();
        }
    }

    boolean awaitEnd(long ms) {
        long until = System.nanoTime() + ms * 1_000_000;
        synchronized (lock) {
            try {
                while (!ended) {
                    long left = (until - System.nanoTime()) / 1_000_000;
                    if (left <= 0) return false;
                    lock.wait(left);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return ended;
        }
    }

    @Override
    public void run() {
        try {
            while (step()) {
                // step() does the work
            }
        } catch (InterruptedException e) {
            shut();
        } finally {
            Target a;
            Target b;
            synchronized (lock) {
                closed = true;
                a = current;
                b = next;
                current = null;
                next = null;
                lock.notifyAll();
            }
            if (a != null) a.release();
            if (b != null) b.release();
            end.run();
            synchronized (lock) {
                ended = true;
                lock.notifyAll();
            }
        }
    }

    private boolean step() throws InterruptedException {
        Target old = null;
        Target now;
        synchronized (lock) {
            while (!closed && next == null) {
                long left = dirty && current != null ? since + (atOnce ? intervalMs : Math.max(intervalMs, pauseMs)) - clock.getAsLong() : Long.MAX_VALUE;
                if (left <= 0) break;
                if (left == Long.MAX_VALUE) lock.wait();
                else lock.wait(left);
            }
            if (closed) return false;
            if (next != null) {
                old = current;
                current = next;
                next = null;
                lock.notifyAll();
            }
            dirty = false;
            atOnce = false;
            now = current;
            drawing = true;
            since = clock.getAsLong();
        }
        if (old != null) old.release();
        boolean good = now.draw();
        long pause = now.pauseMs();
        synchronized (lock) {
            drawing = false;
            pauseMs = pause;
            if (good) return true;
            current = null;
            lock.notifyAll();
            // Without a new surface there is nothing left to do.
            if (next == null) closed = true;
        }
        now.failed();
        now.release();
        return true;
    }
}
