/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

/**
 * All that {@link CarDrawing} needs to draw. Behind it is a Canvas of Android, or in tests and for the pictures in the
 * documentation something on a PC. So the drawing itself has no Android classes. Colours are 0xAARRGGBB.
 */
interface Pen {
    /** A dash and the space after it, for a line of the width 1. The round ends reach into the space. */
    float DASH = 1.25f;
    float SPACE = 2.6f;

    /** Moves, makes bigger and, with a quarter, turns the front of what follows to the right. */
    void push(float x, float y, float scale, boolean quarter);

    void pop();

    void fill(Shape s, int color);

    /** With round ends. */
    void stroke(Shape s, int color, float width);

    /** @param width 0 to fill it */
    void circle(float x, float y, float r, int color, float width);

    /** @param width 0 to fill it. @param dashed only with a width */
    void box(float l, float t, float r, float b, float round, int color, float width, boolean dashed);

    /** @param width 0 to fill it */
    void area(float[] corners, int color, float width);

    /** Light that begins at x, y and gets weaker until the radius. Needs memory. */
    void glow(float[] corners, float x, float y, float radius, int near, int far);

    /** Slanting lines inside the corners. */
    void hatch(float[] corners, float gap, int color, float width);

    /** Upright dashes of the lane. */
    void lane(float x, float top, float bottom, int color, float width);

    /** @param middle of its height */
    void text(String s, float left, float middle, float size, int color);

    float textWidth(String s, float size);

    /** See {@link com.hadesvault.radar.Symbols}. */
    void symbol(int symbol, float left, float top, float size);
}
