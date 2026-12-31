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

    /** From the left to the right edge of the shape. */
    static Fade across(Shape s, int[] colors, float... at) {
        float[] b = s.bounds();
        return line(b[0], 0, b[2], 0, colors, at);
    }

    /** From the upper to the lower edge of the shape. */
    static Fade down(Shape s, int[] colors, float... at) {
        float[] b = s.bounds();
        return line(0, b[1], 0, b[3], colors, at);
    }

    /** From the upper left corner of the shape to its right side, 0.7 of the way down. */
    static Fade slant(Shape s, int[] colors, float... at) {
        float[] b = s.bounds();
        float gx = 1 / ((b[2] - b[0]) * 1.49f);
        float gy = 0.7f / ((b[3] - b[1]) * 1.49f);
        float d = gx * gx + gy * gy;
        return line(b[0], b[1], b[0] + gx / d, b[1] + gy / d, colors, at);
    }
}
