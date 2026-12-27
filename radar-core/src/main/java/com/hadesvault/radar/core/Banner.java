package com.hadesvault.radar.core;

import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.SourceState;

/** The one state of a source that the driver is told. Plain features can work also with NOT_AVAILABLE. */
public enum Banner {
    OPENING, RESTING, NO_CAMERA, CAMERA_IN_USE, CAMERA_LOST, CAMERA_LIMIT, CAMERA_PAUSED, CAMERA_BLOCKED, CAMERA_FAILED,
    CAMERA_STOPPED, SCREEN_AWAY, ASK_SCREEN, SOURCE_UNAVAILABLE, NOT_AVAILABLE, STARTING, STOPPED, WATCHING, NOTICE, WARNING, DANGER;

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
            case NOT_SHOWN: return SCREEN_AWAY;
            case NEEDS_CONSENT: return ASK_SCREEN;
            case UNAVAILABLE: return SOURCE_UNAVAILABLE;
            default: break;
        }
        if (flow == StallWatch.State.NO_FRAMES || flow == StallWatch.State.FROZEN) return CAMERA_STOPPED;
        if (detector == null) return NOT_AVAILABLE;
        if (detector == Engine.State.FAILED) return STOPPED;
        switch (flow) {
            case NO_RESULTS: return STOPPED;
            case STARTING: return STARTING;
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

    /** Whether the boxes on the picture are up to date. */
    public boolean live() {
        return ordinal() >= WATCHING.ordinal();
    }

    public boolean canRetry() {
        return this == NO_CAMERA || this == CAMERA_IN_USE || this == CAMERA_LOST || this == CAMERA_LIMIT
                || this == CAMERA_PAUSED || this == CAMERA_BLOCKED || this == CAMERA_FAILED || this == CAMERA_STOPPED || this == STOPPED;
    }
}
