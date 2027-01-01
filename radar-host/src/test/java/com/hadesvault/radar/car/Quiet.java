/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

/** A pen that draws nothing, for tests that look at a few of its orders. */
class Quiet implements Pen {
    @Override
    public void push(float x, float y, float scale, float turn) {
    }

    @Override
    public void pop() {
    }

    @Override
    public void circle(float x, float y, float r, int color, float width) {
    }

    @Override
    public void oval(float x, float y, float rx, float ry, int color, float width) {
    }

    @Override
    public void box(float l, float t, float r, float b, float round, int color, float width) {
    }

    @Override
    public void area(float[] corners, int color, float width) {
    }

    @Override
    public void area(float[] corners, Fade f, float width) {
    }

    @Override
    public void text(String s, float left, float middle, float size, int color) {
    }

    @Override
    public float textWidth(String s, float size) {
        return 0;
    }

    @Override
    public void picture(Picture p, float left, float top, float tone, int ground, float strength) {
    }

    @Override
    public void dashes(float[] corners, int color, float width, float on, float off) {
    }

    @Override
    public void masked(Fade f, Figures.Drawing drawing) {
        drawing.draw(this);
    }

    @Override
    public void bold(boolean on) {
    }

    @Override
    public void pulled(Picture p, float[] m, float tone, int ground, float strength) {
        picture(p, m[4], m[5], tone, ground, strength);
    }
}
