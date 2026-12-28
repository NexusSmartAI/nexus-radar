/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

/**
 * Notices that a source gives the same picture again and again. The engine asks it for each source, whatever features are
 * switched on, so that no surface shows a frozen picture as a live one. Any thread.
 */
public final class FrozenWatch {
    private static final long NOT = -1;

    private byte[] last;
    private long sameMs = NOT;
    private long nearlyMs = NOT;
    private int same;
    private int nearly;
    private boolean frozen;

    /** @param grey always of the same size */
    public synchronized boolean look(byte[] grey, long now, Motion motion) {
        if (last == null || last.length != grey.length) {
            last = grey.clone();
            return frozen;
        }
        int off = 0;
        int far = 0;
        int low = 255;
        int high = 0;
        for (int i = 0; i < grey.length; i++) {
            int v = grey[i] & 0xFF;
            int d = Math.abs(v - (last[i] & 0xFF));
            if (d > 0) off++;
            if (d > 2) far++;
            if (v < low) low = v;
            if (v > high) high = v;
        }
        System.arraycopy(grey, 0, last, 0, grey.length);
        boolean driving = motion.known() && motion.kmh > Thresholds.REVERSE_MAX;
        boolean moving = motion.moving() || motion.choice == Motion.Choice.REVERSING;
        // An even picture, for example of a covered lens, is always the same. That is no proof; Lens reports it.
        boolean shows = high - low >= 30;
        boolean equal = shows && off == 0;
        same = equal ? same + 1 : 0;
        nearly = shows && driving && far <= Thresholds.FROZEN_DRIVING_SHARE * grey.length ? nearly + 1 : 0;
        if (same == 0) sameMs = NOT;
        else if (sameMs == NOT) sameMs = now;
        if (nearly == 0) nearlyMs = NOT;
        else if (nearlyMs == NOT) nearlyMs = now;
        boolean stayed = same >= Thresholds.FROZEN_PICTURES
                && now - sameMs >= (moving ? Thresholds.FROZEN_MOVING_MS : Thresholds.FROZEN_MS);
        boolean stayedDriving = nearly >= Thresholds.FROZEN_PICTURES && now - nearlyMs >= Thresholds.FROZEN_DRIVING_MS;
        // When the car stops, a picture that was already known as frozen is still frozen until it changes.
        frozen = stayed || stayedDriving || frozen && equal;
        return frozen;
    }

    public synchronized boolean frozen() {
        return frozen;
    }

    /** The source starts again. */
    public synchronized void restart() {
        last = null;
        sameMs = nearlyMs = NOT;
        same = nearly = 0;
        frozen = false;
    }
}
