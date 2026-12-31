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
    public void fill(Shape s, int color) {
    }

    @Override
    public void fill(Shape s, Fade f) {
    }

    @Override
    public void stroke(Shape s, int color, float width) {
    }

    @Override
    public void soft(Shape s, int color, float width, float blur) {
    }

    @Override
    public void dashes(Shape s, int color, float width, float on, float off) {
    }

    @Override
    public void circle(float x, float y, float r, int color, float width) {
    }

    @Override
    public void oval(float x, float y, float rx, float ry, int color, float width) {
    }

    @Override
    public void arc(float x, float y, float rx, float ry, float start, float sweep, int color, float width, float on, float off) {
    }

    @Override
    public void broken(float x, float y, float rx, float ry, float start, float sweep, int color, float width, float on, float off) {
    }

    @Override
    public void arc(float x, float y, float rx, float ry, float start, float sweep, Fade f, float width) {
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
    public void glow(float[] corners, float x, float y, float radius, int near, int far) {
    }

    @Override
    public void hatch(float[] corners, float gap, int color, float width) {
    }

    @Override
    public void lane(float x, float top, float bottom, int color, float width) {
    }

    @Override
    public void text(String s, float left, float middle, float size, int color) {
    }

    @Override
    public float textWidth(String s, float size) {
        return 0;
    }

    @Override
    public void symbol(int symbol, float left, float top, float size) {
    }

    @Override
    public void picture(Picture p, float left, float top, float tone, int ground, float strength) {
    }
}
