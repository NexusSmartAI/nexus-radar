/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

/** Colours that change along a line, or from a point outwards. Needs memory, so only for what is kept as a picture. Colours are 0xAARRGGBB. */
final class Fade {
    /** From here, and up to there; or the middle, when there is a {@link #radius}. */
    final float x0, y0, x1, y1;
    /** 0 along a line. */
    final float radius;
    final int[] colors;
    /** Where each colour is, from 0 to 1. */
    final float[] at;

    private Fade(float x0, float y0, float x1, float y1, float radius, int[] colors, float[] at) {
        if (colors.length != at.length) throw new IllegalArgumentException("a place for each colour");
        this.x0 = x0;
        this.y0 = y0;
        this.x1 = x1;
        this.y1 = y1;
        this.radius = radius;
        this.colors = colors;
        this.at = at;
    }

    static Fade line(float x0, float y0, float x1, float y1, int[] colors, float... at) {
        return new Fade(x0, y0, x1, y1, 0, colors, at);
    }

    static Fade round(float x, float y, float radius, int[] colors, float... at) {
        return new Fade(x, y, x, y, radius, colors, at);
    }
}
