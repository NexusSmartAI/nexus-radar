/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

/** On which side of the road one drives. Oncoming traffic is on the other one. */
public enum Traffic {
    LEFT_HAND(1), RIGHT_HAND(-1),
    /** Then no lane is guessed from the way in which a thing moves. */
    UNKNOWN(0);

    /** Where oncoming traffic is: 1 to the right of the own lane, -1 to the left. */
    final int oncoming;

    Traffic(int oncoming) {
        this.oncoming = oncoming;
    }
}
