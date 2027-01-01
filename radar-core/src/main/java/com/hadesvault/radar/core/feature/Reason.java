/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

/** Why a feature has its state. */
public enum Reason {
    NONE,
    /** Works, but only at another speed than now. */
    WAITS_FOR_SPEED,
    /** Works only while reversing, and nothing says that the car is reversing. */
    WAITS_FOR_REVERSING,
    /** Works, but sees no lane lines now. */
    WAITS_FOR_LINES,
    /** Works, but looks so rarely that its warnings come late or not at all. */
    TOO_SLOW,
    /** This version does not have the feature. */
    NOT_BUILT,
    NO_MODEL,
    NO_VIEW,
    /** The user has not confirmed place and mirroring yet. */
    VIEW_NOT_CHECKED,
    /** Horizon or other lines of the view are missing. */
    LINES_MISSING,
    /** The user has not said that the cameras sit where the measured ones do, so there are no places in metres. */
    PLACES_OFF,
    SWITCHED_OFF,
    NOT_RUNNING,
    STARTING,
    /** No camera that this feature could use gives pictures now. */
    NO_PICTURE,
    NO_SPEED,
    FAILED,
    /** The library for the detection ended the app the last time. It waits for a tap. */
    ENDED_THE_APP
}
