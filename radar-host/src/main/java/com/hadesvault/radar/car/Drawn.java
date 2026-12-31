/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

/**
 * What the last drawing showed of all that changes with the time alone: the arcs of the ring, the lines of the lane and the scale.
 * So a new drawing is needed neither too early nor too late. One thread draws, another one may ask. No Android classes.
 */
final class Drawn {
    /** The lines of the lane stay so long after the last look that has seen both, so that they do not blink. */
    static final long LINES_MS = 1000;

    private boolean any;
    private int steps;
    private boolean lines;
    private long linesMs = CarState.Drive.NO_LINES;
    private boolean back;
    private long scaleMs;

    /** @return whether the lines are shown at this moment */
    synchronized boolean lines(CarState state, boolean back, long now) {
        linesMs = newest(state);
        this.back = back;
        return lines = shows(linesMs, now);
    }

    /** @param scaleMs when the scale changes without anything new, see {@link Stage.Choice#dueMs} */
    synchronized void drawn(CarState state, long scaleMs, long now) {
        any = true;
        steps = Ring.steps(state, now);
        this.scaleMs = scaleMs;
    }

    /** Whether this state would look different now, as far as this class knows it. */
    synchronized boolean differs(CarState state, long now) {
        return any && (now >= scaleMs || steps != Ring.steps(state, now) || lines != shows(newest(state), now));
    }

    synchronized void forget() {
        any = false;
    }

    private long newest(CarState state) {
        return Math.max(linesMs, state.drive.linesMs);
    }

    /** While the car reverses nobody looks for them. */
    private boolean shows(long seenMs, long now) {
        return seenMs != CarState.Drive.NO_LINES && now - seenMs < LINES_MS && !back;
    }
}
