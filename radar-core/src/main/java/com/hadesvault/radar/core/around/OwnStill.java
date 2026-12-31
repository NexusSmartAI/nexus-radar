/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

/**
 * Whether the own car stands, from the small grey pictures of all views. It only ever says "stands" or nothing. It is used for the
 * places in {@link Around} only, never for alerts or for the order of the looks. One thread only.
 */
public final class OwnStill {
    /** @param views numbers of the views go from 0 to this */
    public OwnStill(int views) {
    }

    /**
     * One more picture of a view. None of a frozen source may come here: it would look like a standing car.
     *
     * @param grey 320x180, not kept
     * @param ms   when it was taken
     * @return the pictures say that the own car stands; false: they say nothing
     */
    public boolean look(int view, byte[] grey, long ms) {
        return false;
    }
}
