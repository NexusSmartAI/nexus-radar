/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import com.hadesvault.radar.core.source.SourceState;

import java.util.List;

/**
 * Whether Radar has any new picture at all. Without one no side of the car is watched, and the driver must know it: one sign,
 * and one short sound for each outage. But the recorder of the player needs some time after a start, and it stops before the
 * player goes to sleep, so neither of these may make a sound. One thread. No Android classes.
 */
public final class Outage {
    /**
     * STARTING: no picture yet, which is normal now. NO_PICTURES: no side is watched; say so in one clear place, instead of
     * once for each side.
     */
    public enum State { NONE, STARTING, NO_PICTURES }

    /** A slow stick can hold the recorder up for more than a second. */
    static final long LIMIT_MS = 3000;
    /** After a start of the player the first picture came after 7 to 16 seconds, once after 37. */
    static final long START_MS = 45_000;
    /** After a tap the player and its recorder have run for long. */
    static final long TAPPED_MS = 10_000;
    /** With the engine the recorder ends first and then the player. A moving car is surely on; a standing one perhaps not. */
    static final long STANDING_MS = 15_000;
    /** A recorder that stutters is one outage and makes one sound. */
    static final long STEADY_MS = 10_000;
    private static final long NEVER = Long.MIN_VALUE;

    private State state = State.NONE;
    private long begunMs = NEVER;
    private long startMs;
    private long lookedMs;
    /** The last picture before the present outage, or the start. */
    private long lostMs;
    private long backMs;
    private boolean alone;
    private boolean told;
    private boolean dark;

    /** Radar starts. @param tapped by the user, so the player is not just starting */
    void begin(long now, boolean tapped) {
        begunMs = lookedMs = now;
        startMs = tapped ? TAPPED_MS : START_MS;
        backMs = now;
        alone = !tapped;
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
     * @param moving    the car surely drives
     * @param awake     the screen of the player is on
     * @param known     the driver knows why there is no picture, or a warning has just rung for it
     * @return true once in each outage: now is the time for the sound
     */
    boolean look(long now, long pictureMs, boolean moving, boolean awake, boolean known) {
        if (begunMs == NEVER) return false;
        // The player has slept, or its screen was off: for the recorder that is a new start.
        boolean slept = now - lookedMs > Nap.SLEPT_MS || awake && dark && now - pictureMs > LIMIT_MS;
        if (slept) begin(now, false);
        dark = !awake;
        lookedMs = now;
        boolean any = pictureMs >= begunMs;
        long last = any ? pictureMs : begunMs;
        long gap = now - last;
        if (gap <= (any ? LIMIT_MS : startMs)) {
            if (state == State.NO_PICTURES) backMs = now;
            state = any ? State.NONE : State.STARTING;
            if (any && now - backMs >= STEADY_MS) told = false;
            return false;
        }
        lostMs = last;
        state = State.NO_PICTURES;
        told |= known;
        if (told || !awake || !moving && gap < STANDING_MS) return false;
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
        return alone && state == State.STARTING;
    }

    /** How long there has been no picture. */
    long lasts(long now) {
        return state == State.NO_PICTURES ? now - lostMs : 0;
    }
}
