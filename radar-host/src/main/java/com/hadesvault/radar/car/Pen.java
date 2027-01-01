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

    /** @param width 0 to fill it */
    void circle(float x, float y, float r, int color, float width);

    /** @param width 0 to fill it */
    void oval(float x, float y, float rx, float ry, int color, float width);

    /** @param width 0 to fill it */
    void box(float l, float t, float r, float b, float round, int color, float width);

    /** With round corners as a line. Two corners are one line. @param width 0 to fill it */
    void area(float[] corners, int color, float width);

    /** Needs memory. @param width 0 to fill it */
    void area(float[] corners, Fade f, float width);

    /** A broken line around it, with dashes of the first length and gaps of the second. Needs memory. */
    void dashes(float[] corners, int color, float width, float on, float off);

    /** Draws it with so much of it at each place as the fade is opaque there. Slow and needs memory. */
    void masked(Fade f, Figures.Drawing drawing);

    /** For the texts that follow, until it is switched off. */
    void bold(boolean on);

    /** @param middle of its height */
    void text(String s, float left, float middle, float size, int color);

    float textWidth(String s, float size);

    /**
     * Copies a picture, one of its pixels to one unit.
     *
     * @param tone     1 as it is, 0 like the ground
     * @param strength 1 as it is, 0 not to be seen
     */
    void picture(Picture p, float left, float top, float tone, int ground, float strength);

    /**
     * The same, but pulled: a pixel x, y of it goes to m0 x + m2 y + m4 and m1 x + m3 y + m5.
     */
    void pulled(Picture p, float[] m, float tone, int ground, float strength);
}
