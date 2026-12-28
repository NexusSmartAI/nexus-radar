/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

/** How hard it is for the player at the moment, from heat and free memory. */
enum Strain {
    /** About 15 to 20 pictures in a second for each source. */
    NONE(50),
    SOME(150),
    /** Also only one camera at a time. */
    HIGH(400);

    /** Shortest time between two pictures of one source. */
    final long pauseMs;

    Strain(long pauseMs) {
        this.pauseMs = pauseMs;
    }

    /** Rises at once and falls only after a calm time, so that cameras are not opened and closed all the time. */
    static final class Watch {
        static final long CALM_MS = 60_000;
        /** Values of PowerManager: THERMAL_STATUS_MODERATE and THERMAL_STATUS_SEVERE. */
        private static final int WARM = 2, HOT = 3;

        private Strain now = NONE;
        private long lastMs;
        private boolean lowBefore;

        /**
         * @param thermal   thermal status of Android, 0 when it does not tell it
         * @param low       Android says that memory is low
         * @param available free memory
         * @param threshold Android ends other apps below this
         */
        Strain update(int thermal, boolean low, long available, long threshold, long timeMs) {
            Strain found = NONE;
            if (thermal >= WARM || low || available < threshold + threshold / 2) found = SOME;
            // Short lows are normal when another app starts.
            if (thermal >= HOT || low && lowBefore) found = HIGH;
            lowBefore = low;
            if (found.compareTo(now) >= 0) {
                now = found;
                lastMs = timeMs;
            } else if (timeMs - lastMs >= CALM_MS) {
                now = values()[now.ordinal() - 1];
                lastMs = timeMs;
            }
            return now;
        }
    }
}
