/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

/**
 * When the widgets get something new. Their pictures cost much and come seldom, so one whose figures are still plain forms is held
 * back until these are ready, which takes a moment; but never one with new words. No Android classes.
 */
final class PushPlan {
    static final long PICTURE_MS = 2000, TEXT_MS = 500;
    /** Longer nobody waits for a figure. */
    static final long WAIT_MS = 1000;

    private long pushedMs = -PICTURE_MS;
    private long heldMs = -1;
    /** The last picture had plain forms. */
    private boolean plain;

    /**
     * @param changed there are new words
     * @param draws   a picture belongs to it
     * @param waits   figures are being made now
     */
    boolean due(long now, boolean changed, boolean draws, boolean waits) {
        if (changed) return now - pushedMs >= TEXT_MS;
        if (!draws) return false;
        return now - pushedMs >= PICTURE_MS || plain && !waits;
    }

    /** After the drawing. @return whether to push it now, and not to draw again at the next turn */
    boolean push(long now, boolean changed, boolean waits) {
        if (waits && !changed) {
            if (heldMs < 0) heldMs = now;
            if (now - heldMs < WAIT_MS) return false;
        }
        heldMs = -1;
        plain = waits;
        pushedMs = now;
        return true;
    }
}
