/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

/**
 * What a slow, middle or fast player does. It is chosen by {@link SpeedMeter} from what the player can really do, never from
 * its name. The limits are estimated: only one player was measured, and it is a middle one.
 */
public enum PlayerSpeed {
    /** Only the views that matter most are looked at regularly. The others are not watched, and Radar has to say so. */
    SLOW(false, 500),
    /** All views in the owner's order. This is what the first player does; an unknown one begins here. */
    MIDDLE(true, 0),
    /** The same; each view simply gets more looks. */
    FAST(true, 0);

    /** Looks in a second that are possible within Radar's share of the processor. */
    static final float MIDDLE_FROM = 1.5f, FAST_FROM = 4;
    /**
     * With fewer looks at a view its answers are too old to be of use: that begins at a half, see LookPlan.USEFUL_MS, and some
     * time goes into waiting for the next picture.
     */
    static final float LEAST_FOR_A_VIEW = 0.6f;

    /** The road lines are looked for too. */
    public final boolean lines;
    /** Least time between two pictures on the live page; 0: as many as come. */
    public final int pictureMs;

    PlayerSpeed(boolean lines, int pictureMs) {
        this.lines = lines;
        this.pictureMs = pictureMs;
    }

    static PlayerSpeed of(float looks) {
        return looks < MIDDLE_FROM ? SLOW : looks < FAST_FROM ? MIDDLE : FAST;
    }

    /**
     * How many views can be looked at regularly, at least one. The first ones in the order of the moment are meant, so the rear
     * comes first while reversing.
     *
     * @param looks see {@link SpeedMeter#looks()}
     * @param all   views that give pictures
     */
    public int views(float looks, int all) {
        if (this != SLOW) return all;
        return Math.max(Math.min(1, all), Math.min(all, (int) (looks / LEAST_FOR_A_VIEW)));
    }
}
