/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

/** Where a thing is, seen across the own way. Left and right are those of the driver. */
public enum Lane {
    OWN,
    /** The next lane to that side, or the edge of the road there. */
    LEFT, RIGHT,
    /** Farther to that side than one lane. */
    FAR_LEFT, FAR_RIGHT,
    /** Standing beside the own lane while the own car drives. The sign of x tells the side. */
    ROADSIDE,
    /** Nobody knows, and it must be drawn so. {@link AroundThing#ownPossible} tells whether it can be the own lane. */
    UNCLEAR;

    public boolean left() {
        return this == LEFT || this == FAR_LEFT;
    }

    public boolean right() {
        return this == RIGHT || this == FAR_RIGHT;
    }
}
