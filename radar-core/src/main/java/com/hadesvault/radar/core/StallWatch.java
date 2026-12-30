/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

/** Notices within about a second that pictures or answers stopped coming. Any thread. */
public final class StallWatch {
    public static final long LIMIT_MS = 1000;
    /** Time for the first picture. The app shows "starting" meanwhile. */
    public static final long START_MS = 3000;
    /**
     * The same for the first answer, once pictures come. Just after a start the player is busy, all sides wait for the same
     * detector, and "stopped" would be wrong. A detector that hangs is found by the engine after the same time.
     */
    static final long FIRST_ANSWER_MS = 20_000;
    private static final long NEVER = Long.MIN_VALUE;

    /**
     * Three do not come from here, but from the engine. FROZEN: pictures come, but always the same one, see FrozenWatch.
     * TOO_SLOW: answers come, but so rarely that they are of little use. SELDOM: pictures come, but by plan nobody looks at
     * them, because the player is too slow for all views and others matter more now. That is no fault.
     */
    public enum State { STARTING, RUNNING, NO_FRAMES, FROZEN, NO_RESULTS, TOO_SLOW, SELDOM }

    private long startMs = NEVER;
    private long frameMs = NEVER;
    private long readyMs = NEVER;
    private long resultMs = NEVER;

    /** Longest normal time between two answers; longer when several sources share the detector. */
    private long resultLimitMs = LIMIT_MS;

    public synchronized void resultLimit(long ms) {
        resultLimitMs = Math.max(LIMIT_MS, ms);
    }

    /** The camera runs from now on. */
    public synchronized void start(long now) {
        startMs = now;
        frameMs = NEVER;
        resultMs = NEVER;
    }

    public synchronized void frame(long now) {
        frameMs = now;
    }

    /** The detector is loaded. */
    public synchronized void ready(long now) {
        readyMs = now;
    }

    /** The detector looks at this view again after it was left out by plan: its first answer needs time again. */
    synchronized void again(long now) {
        if (readyMs != NEVER) readyMs = now;
        resultMs = NEVER;
    }

    public synchronized void result(long now) {
        resultMs = now;
    }

    /** @param detection false when only the camera picture is shown */
    public synchronized State check(long now, boolean detection) {
        if (startMs == NEVER) return State.STARTING;
        if (frameMs == NEVER) return now - startMs > START_MS ? State.NO_FRAMES : State.STARTING;
        if (now - frameMs > LIMIT_MS) return State.NO_FRAMES;
        if (!detection) return State.RUNNING;
        if (readyMs == NEVER) return State.STARTING;
        if (resultMs == NEVER) {
            return now - Math.max(startMs, readyMs) > Math.max(FIRST_ANSWER_MS, resultLimitMs) ? State.NO_RESULTS : State.STARTING;
        }
        return now - resultMs > resultLimitMs ? State.NO_RESULTS : State.RUNNING;
    }
}
