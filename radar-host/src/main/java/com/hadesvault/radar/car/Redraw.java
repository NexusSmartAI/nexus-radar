/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

/**
 * When a view is drawn next. At most one drawing waits at any time: Android keeps each delayed order of a view, so without this every
 * new state would begin one more endless row of drawings. New states keep to the {@link Pace} too, only an alert does not wait.
 * One thread. No Android classes.
 */
public final class Redraw {
    /** The view. */
    public interface Host {
        /** Draw soon; several calls before the drawing are one. */
        void invalidate();

        boolean postDelayed(Runnable r, long ms);

        boolean removeCallbacks(Runnable r);
    }

    private final Host host;
    private final Pace pace;
    private final int share;
    private final Runnable due = this::due;
    private boolean waits;
    private long dueMs;
    private boolean any;
    private long beganMs;

    /** @param share see {@link Pace#next} */
    public Redraw(Host host, Pace pace, int share) {
        this.host = host;
        this.pace = pace;
        this.share = share;
    }

    /** There is something new to show. @param atOnce an alert has changed */
    public void changed(long now, boolean atOnce) {
        if (atOnce || !any) {
            forget();
            host.invalidate();
            return;
        }
        plan(beganMs + pace.next(share), now);
    }

    /** After each drawing. @param moving it should be drawn again soon, although nothing is new */
    public void drawn(long began, long now, boolean moving) {
        forget();
        any = true;
        beganMs = began;
        pace.took(now - began);
        // Time for the other work of this thread in any case.
        if (moving) plan(Math.max(now + 1, began + pace.next(share)), now);
    }

    private void plan(long at, long now) {
        if (waits && dueMs <= at) return;
        forget();
        if (at <= now) {
            host.invalidate();
            return;
        }
        waits = true;
        dueMs = at;
        host.postDelayed(due, at - now);
    }

    private void forget() {
        if (waits) host.removeCallbacks(due);
        waits = false;
    }

    private void due() {
        waits = false;
        host.invalidate();
    }
}
