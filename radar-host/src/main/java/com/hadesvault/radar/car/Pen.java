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
    /** Moves, makes bigger and turns what follows. @param turn in degrees; 90 turns its front to the right */
    void push(float x, float y, float scale, float turn);

    void pop();

    void fill(Shape s, int color);

    /** Needs memory. */
    void fill(Shape s, Fade f);

    /** With round ends. */
    void stroke(Shape s, int color, float width);

    /**
     * A shadow or a glow, without an edge. Slow and needs memory.
     *
     * @param width 0 to fill it
     * @param blur  how far its edge is spread
     */
    void soft(Shape s, int color, float width, float blur);

    /** A broken line around it, with dashes of the first length and gaps of the second. Needs memory. */
    void dashes(Shape s, int color, float width, float on, float off);

    /** @param width 0 to fill it */
    void circle(float x, float y, float r, int color, float width);

    /** @param width 0 to fill it */
    void oval(float x, float y, float rx, float ry, int color, float width);

    /**
     * A part of the edge of an oval, with round ends.
     *
     * @param start in degrees, 0 = right, 90 = down
     * @param on    length of a dash, 0 for a whole line. Only dashes that are new need memory
     */
    void arc(float x, float y, float rx, float ry, float start, float sweep, int color, float width, float on, float off);

    /** The same with dashes that have flat ends. Only dashes that are new need memory. */
    void broken(float x, float y, float rx, float ry, float start, float sweep, int color, float width, float on, float off);

    /** The same as a whole line that changes its colour. Needs memory. */
    void arc(float x, float y, float rx, float ry, float start, float sweep, Fade f, float width);

    /** @param width 0 to fill it */
    void box(float l, float t, float r, float b, float round, int color, float width);

    /** @param width 0 to fill it */
    void area(float[] corners, int color, float width);

    /** Needs memory. @param width 0 to fill it */
    void area(float[] corners, Fade f, float width);

    /** Light that begins at x, y and gets weaker until the radius. Needs memory. */
    void glow(float[] corners, float x, float y, float radius, int near, int far);

    /** Slanting lines inside the corners. */
    void hatch(float[] corners, float gap, int color, float width);

    /** Upright dashes of the lane. */
    void lane(float x, float top, float bottom, int color, float width);

    /** @param middle of its height */
    void text(String s, float left, float middle, float size, int color);

    float textWidth(String s, float size);

    /** See {@link com.hadesvault.radar.Symbols}; in the calm colours of {@link CarDrawing#CALM}. */
    void symbol(int symbol, float left, float top, float size);

    /**
     * Copies a picture, one of its pixels to one unit.
     *
     * @param tone     1 as it is, 0 like the ground
     * @param strength 1 as it is, 0 not to be seen
     */
    void picture(Picture p, float left, float top, float tone, int ground, float strength);
}
