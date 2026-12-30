/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import com.hadesvault.radar.core.source.SourceState;

import java.util.List;

/**
 * Whether Radar watches any side of the car at all. Without a new picture it does not, and neither when nothing looks at the
 * pictures. The driver must know it: one sign, and one short sound for each outage. But the recorder of the player needs some time after a start, and it stops before the
 * player goes to sleep, so neither of these may make a sound. One thread. No Android classes.
 */
public final class Outage {
    /**
     * STARTING: no picture yet, which is normal now. NO_PICTURES: no side is watched; say so in one clear place, instead of
     * once for each side. NOT_WATCHED: there are pictures, but the detection has stopped or is much too slow for all of them.
     */
    public enum State {
        NONE, STARTING, NO_PICTURES, NOT_WATCHED;

        /** No side is watched, and that is a fault. */
        public boolean out() {
            return this == NO_PICTURES || this == NOT_WATCHED;
        }
    }

    /** A slow stick can hold the recorder up for more than a second. */
    static final long LIMIT_MS = 3000;
    /** After a start of the player the first picture came after 7 to 16 seconds, once after 37. */
    static final long START_MS = 45_000;
    /** When only Radar has just started, the player and its recorder have run for long. */
    static final long RUNS_MS = 10_000;
    /** The detection has watched a side and does it no more. A single late answer is no outage. */
    static final long WATCH_MS = 5000;
    /** The detector needs some time for its first answer; when it has to find its fastest way first, much more. */
    static final long FIRST_MS = 45_000;
    /** With the engine the recorder ends first and then the player. A moving car is surely on; a standing one perhaps not. */
    static final long STANDING_MS = 15_000;
    /** A recorder that stutters is one outage and makes one sound. */
    static final long STEADY_MS = 10_000;
    private static final long NEVER = Long.MIN_VALUE;

    private State state = State.NONE;
    private long begunMs = NEVER;
    private long startMs;
    private long lookedMs;
    /** The last good moment before the present outage, or the start. */
    private long lostMs;
    /** End of the last outage, and of the last time without pictures. */
    private long backMs;
    private long picturesMs;
    private boolean early;
    private boolean told;
    /** The screen was off while the car stood. */
    private boolean dark;

    /**
     * Radar starts.
     *
     * @param justStarted the player too. Not when Radar comes back in the middle of a drive: then the recorder has run for
     *                    long, and what is wrong must not be hidden
     */
    void begin(long now, boolean justStarted) {
        begunMs = lookedMs = now;
        startMs = justStarted ? START_MS : RUNS_MS;
        backMs = picturesMs = now;
        early = justStarted;
        told = dark = false;
        state = State.STARTING;
    }

    void end() {
        begunMs = NEVER;
        state = State.NONE;
    }

    boolean watches() {
        return begunMs != NEVER;
    }

    /**
     * With each tick, a few times a second.
     *
     * @param pictureMs time of the newest picture; anything before the start counts as none
     * @param watchedMs when a side was surely watched the last time, in the same way
     * @param moving    the car surely drives
     * @param awake     the screen of the player is on. Many drivers switch it off at night and go on driving
     * @param known     the driver knows why there is no picture, or a warning has just rung for it
     * @return true once in each outage: now is the time for the sound
     */
    boolean look(long now, long pictureMs, long watchedMs, boolean moving, boolean awake, boolean known) {
        if (begunMs == NEVER) return false;
        // The player has slept, or its screen was off in a parked car: for the recorder that is a new start.
        boolean slept = now - lookedMs > Nap.SLEPT_MS || awake && dark && now - pictureMs > LIMIT_MS;
        if (slept) begin(now, true);
        dark = !awake && !moving;
        lookedMs = now;
        boolean any = pictureMs >= begunMs;
        long last = any ? pictureMs : begunMs;
        State then = state;
        if (now - last > (any ? LIMIT_MS : startMs)) {
            state = State.NO_PICTURES;
        } else {
            if (then == State.NO_PICTURES || !any) picturesMs = now;
            state = any ? State.NONE : State.STARTING;
            boolean seen = watchedMs >= begunMs;
            long since = seen ? Math.max(watchedMs, picturesMs) : picturesMs;
            if (any && now - since > (seen ? WATCH_MS : FIRST_MS)) {
                state = State.NOT_WATCHED;
                last = since;
            }
        }
        if (!state.out()) {
            if (then.out()) backMs = now;
            if (any && now - backMs >= STEADY_MS) told = false;
            return false;
        }
        if (!then.out()) lostMs = last;
        told |= known;
        if (told || !awake && !moving || !moving && now - last < STANDING_MS) return false;
        told = true;
        return true;
    }

    /**
     * All sources are away for a reason that the driver sees or has to answer himself: the car shows its own reversing view,
     * the 360 window is closed, or Android asks him.
     */
    static boolean away(List<SourceState> all) {
        for (SourceState s : all) {
            if (s != SourceState.IN_USE && s != SourceState.LOST && s != SourceState.PAUSED && s != SourceState.NOT_SHOWN
                    && s != SourceState.SCREEN_TAKEN && s != SourceState.NEEDS_CONSENT) return false;
        }
        return !all.isEmpty();
    }

    public State state() {
        return state;
    }

    /** The player has just started, so that its recorder does not write yet is no news. */
    boolean early() {
        return early && state == State.STARTING;
    }

    /** How long no side has been watched. */
    long lasts(long now) {
        return state.out() ? now - lostMs : 0;
    }
}
