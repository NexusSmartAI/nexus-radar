/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar;

import com.hadesvault.radar.core.Banner;

/**
 * Whether Radar looks at a side of the car now. The driver needs no more than this word; why a side is not watched stands on
 * the page of the cameras. All faults are the same here, also new ones: what is not surely watched is not watched.
 */
public enum Watch {
    NOT, STARTING,
    /** One of two cameras of the side is not watched. */
    PARTLY,
    YES;

    /** @param picture a live picture is there */
    public static Watch of(boolean picture, Banner b) {
        if (b == Banner.OPENING || b == Banner.STARTING) return STARTING;
        return picture && b.live() ? YES : NOT;
    }

    /** At least by one camera. */
    public boolean watched() {
        return this == PARTLY || this == YES;
    }

    /** For two cameras that look to the same side. */
    Watch and(Watch o) {
        if (this == o) return this;
        return watched() || o.watched() ? PARTLY : STARTING;
    }
}
