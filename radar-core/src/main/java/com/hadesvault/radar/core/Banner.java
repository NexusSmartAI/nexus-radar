/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.recorder.RecorderCause;
import com.hadesvault.radar.core.source.SourceState;

/** The one state of a source that the driver is told. Plain features can work also with NOT_AVAILABLE. */
public enum Banner {
    OPENING, RESTING, NO_CAMERA, CAMERA_IN_USE, CAMERA_LOST, CAMERA_LIMIT, CAMERA_PAUSED, CAMERA_BLOCKED, CAMERA_FAILED,
    CAMERA_STOPPED, CAMERA_GUARDED, NO_STICK, NOT_RECORDING, RECORDER_PAUSED, STICK_BUSY, STICK_SLOW, STICK_FULL,
    STICK_EMPTY, RECORDER_NOT_STARTED, SCREEN_AWAY, ASK_SCREEN, SCREEN_TAKEN, SOURCE_UNAVAILABLE, NOT_AVAILABLE,
    DETECTION_OFF, STARTING, STOPPED, TOO_SLOW, SELDOM, WATCHING, NOTICE, WARNING, DANGER;

    /** @param detector null when this build cannot detect anything */
    public static Banner of(SourceState source, Engine.State detector, StallWatch.State flow, AlertLevel alert) {
        switch (source) {
            case OPENING: return OPENING;
            case RESTING: return RESTING;
            case MISSING: return NO_CAMERA;
            case IN_USE: return CAMERA_IN_USE;
            case LOST: return CAMERA_LOST;
            case LIMIT: return CAMERA_LIMIT;
            case PAUSED: return CAMERA_PAUSED;
            case BLOCKED: return CAMERA_BLOCKED;
            case FAILED: return CAMERA_FAILED;
            case GUARDED: return CAMERA_GUARDED;
            case NO_STICK: return NO_STICK;
            case NOT_RECORDING: return NOT_RECORDING;
            case NOT_SHOWN: return SCREEN_AWAY;
            case NEEDS_CONSENT: return ASK_SCREEN;
            case SCREEN_TAKEN: return SCREEN_TAKEN;
            case UNAVAILABLE: return SOURCE_UNAVAILABLE;
            default: break;
        }
        if (flow == StallWatch.State.NO_FRAMES || flow == StallWatch.State.FROZEN) return CAMERA_STOPPED;
        if (detector == null) return NOT_AVAILABLE;
        if (detector == Engine.State.SWITCHED_OFF) return DETECTION_OFF;
        if (detector == Engine.State.FAILED) return STOPPED;
        switch (flow) {
            case NO_RESULTS: return STOPPED;
            case STARTING: return STARTING;
            case TOO_SLOW: return TOO_SLOW;
            case SELDOM: return SELDOM;
            default: break;
        }
        if (detector == Engine.State.LOADING) return STARTING;
        switch (alert) {
            case NOTICE: return NOTICE;
            case WARNING: return WARNING;
            case DANGER: return DANGER;
            default: return WATCHING;
        }
    }

    /** The same for a view of the recorder, with the reason when it is known. A stick that hangs leaves the last state behind it. */
    Banner because(RecorderCause why) {
        if (why == RecorderCause.STICK_SLOW && (this == OPENING || this == CAMERA_STOPPED)) return STICK_SLOW;
        if (this != NOT_RECORDING) return this;
        switch (why) {
            case PAUSED: return RECORDER_PAUSED;
            case STICK_BUSY: return STICK_BUSY;
            case STICK_SLOW: return STICK_SLOW;
            case FULL: return STICK_FULL;
            case EMPTY: return STICK_EMPTY;
            case NOT_STARTED: return RECORDER_NOT_STARTED;
            default: return this;
        }
    }

    /** Whether the boxes on the picture are up to date. */
    public boolean live() {
        return ordinal() >= WATCHING.ordinal();
    }

    /** Only Android's question about the screen helps, and only after a tap: another app may need the screen now. */
    public boolean asksScreen() {
        return this == ASK_SCREEN || this == SCREEN_TAKEN;
    }

    public boolean canRetry() {
        return this == NO_CAMERA || this == CAMERA_IN_USE || this == CAMERA_LOST || this == CAMERA_LIMIT
                || this == CAMERA_PAUSED || this == CAMERA_BLOCKED || this == CAMERA_FAILED || this == CAMERA_STOPPED
                || this == DETECTION_OFF || this == STOPPED;
    }
}
