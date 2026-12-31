/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

/** Why no video of the recorder grows now, so that the driver can do something about it. NONE: nobody knows more. */
public enum RecorderCause {
    NONE,
    /** It has written a moment ago, and probably goes on by itself. */
    PAUSED,
    /** The app around Radar copies to the same stick. */
    STICK_BUSY,
    /** A call to the stick does not come back. */
    STICK_SLOW,
    FULL,
    /** Its newest videos hold nothing. */
    EMPTY,
    /** Not one video since the start of the player. */
    NOT_STARTED;

    /** A shorter pause has nothing to do with a full stick, also when little is free: many recorders keep it nearly full. */
    static final long SURE_MS = 10_000;
    static final long PAUSE_MS = 60_000;
    /** After a start the first picture came after 7 to 37 seconds. */
    static final long START_MS = 45_000;
    static final long LEAST_FREE = 300L << 20;

    /**
     * @param copying the app around Radar says so
     * @param pauseMs since a video has grown, or -1: not since the start
     * @param upMs    since the start, or since the player woke up
     * @param free    bytes, or -1 when not known
     * @param empty   see {@link VideoSearch#onlyEmpty}
     */
    static RecorderCause of(boolean copying, long pauseMs, long upMs, long free, boolean empty) {
        if (copying) return STICK_BUSY;
        if (pauseMs >= 0 && pauseMs < SURE_MS) return PAUSED;
        if (empty) return EMPTY;
        if (free >= 0 && free < LEAST_FREE) return FULL;
        if (pauseMs >= 0) return pauseMs < PAUSE_MS ? PAUSED : NONE;
        return upMs > START_MS ? NOT_STARTED : NONE;
    }
}
