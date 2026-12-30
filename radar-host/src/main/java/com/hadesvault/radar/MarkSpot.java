/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar;

/** Where the symbol of a seen object stands: on its box when that is big, else beside it. Allocates nothing. */
public final class MarkSpot {
    /** A box with this many symbols side by side still shows what is in it. */
    private static final float ROOM = 1.8f;
    private static final float SHARE = 0.45f;

    /** The result of the last call; left and top corner and side length. */
    public float left;
    public float top;
    public float size;
    public boolean onBox;

    /**
     * All in pixels of the picture, which begins at 0, 0.
     *
     * @param least smallest side of the symbol, so that it can be read
     * @param most  biggest side
     */
    public void place(float l, float t, float r, float b, float width, float height, float least, float most) {
        float side = Math.min(r - l, b - t);
        onBox = side >= least * ROOM;
        float gap = least * 0.15f;
        if (onBox) {
            size = Math.max(least, Math.min(most, side * SHARE));
            left = l + gap;
            top = t + gap;
        } else {
            size = least;
            left = r + gap + size <= width ? r + gap : l - gap - size;
            top = (t + b - size) / 2;
        }
        size = Math.min(size, Math.min(width, height));
        left = Math.max(0, Math.min(left, width - size));
        top = Math.max(0, Math.min(top, height - size));
    }
}
