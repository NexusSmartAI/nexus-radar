/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import com.hadesvault.radar.core.source.Place;

/** Which part of the ring around the car sign stands for a place. The front is up. Free of Android. */
final class SignShape {
    /** Between two neighbours, degrees. */
    private static final int GAP = 18;

    private SignShape() {
    }

    /** Canvas angle: clockwise from the right side. */
    static int start(Place p) {
        switch (p) {
            case RIGHT: return 315 + GAP / 2;
            case REAR: return 45 + GAP / 2;
            case LEFT: return 135 + GAP / 2;
            case FRONT: return 225 + GAP / 2;
            default: return 0;
        }
    }

    static int sweep(Place p) {
        return p == Place.TOP ? 360 : p == Place.INSIDE ? 0 : 90 - GAP;
    }
}
