/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

/** What a source does now. */
public enum SourceState {
    OPENING, RUNNING,
    /** Gave the camera up for a moment, because the player cannot open all of them at once. */
    RESTING,
    /** The chosen camera is not there any more. */
    MISSING,
    /** Another app holds it. */
    IN_USE,
    /** Another app took it, or it was unplugged. */
    LOST,
    /** The player does not open so many cameras at once. */
    LIMIT,
    /** Given up, because another app uses a camera: it may be the reversing view. */
    PAUSED,
    /** Android or the owner of the device does not allow it. */
    BLOCKED,
    FAILED,
    /** Screen part: the fixed place looks different, so something else than the 360 picture is shown. Comes back by itself. */
    NOT_SHOWN,
    /** Recorder: no USB stick or memory card is in. Comes back by itself, like the next one. */
    NO_STICK,
    /** Recorder: a stick is in, but no video grows on it. */
    NOT_RECORDING,
    /** Camera: never opened on this player, because its own 360 app needs them, see CameraGuard. */
    GUARDED,
    /** Screen part: Android has to ask the user first. */
    NEEDS_CONSENT,
    /** Screen part: another app reads the screen now, or the user has ended it. Android 9 lets only one app do it. */
    SCREEN_TAKEN,
    /** This version of Radar or of Android cannot use this kind of source. */
    UNAVAILABLE;

    /**
     * After these the camera is opened again only by a tap: the other app may be the factory reversing view.
     */
    public boolean needsTap() {
        return this == IN_USE || this == LOST || this == LIMIT || this == FAILED;
    }
}
