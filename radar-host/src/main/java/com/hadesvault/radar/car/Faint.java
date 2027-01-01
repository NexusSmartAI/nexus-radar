/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

/** Hands all orders on, but paler. For parts that are drawn without a picture of them, so it may need memory. No Android classes. */
final class Faint implements Pen {
    private final Pen to;
    private final float strength;

    /** @param strength 1 as it is, 0 not to be seen */
    Faint(Pen to, float strength) {
        this.to = to;
        this.strength = strength;
    }

    private int paler(int color) {
        return Palette.part(color, strength);
    }

    @Override
    public void push(float x, float y, float scale, float turn) {
        to.push(x, y, scale, turn);
    }

    @Override
    public void pop() {
        to.pop();
    }

    @Override
    public void circle(float x, float y, float r, int color, float width) {
        to.circle(x, y, r, paler(color), width);
    }

    @Override
    public void oval(float x, float y, float rx, float ry, int color, float width) {
        to.oval(x, y, rx, ry, paler(color), width);
    }

    @Override
    public void box(float l, float t, float r, float b, float round, int color, float width) {
        to.box(l, t, r, b, round, paler(color), width);
    }

    @Override
    public void area(float[] corners, int color, float width) {
        to.area(corners, paler(color), width);
    }

    @Override
    public void area(float[] corners, Fade f, float width) {
        int[] colors = new int[f.colors.length];
        for (int i = 0; i < colors.length; i++) colors[i] = paler(f.colors[i]);
        to.area(corners, f.radius > 0 ? Fade.round(f.x0, f.y0, f.radius, colors, f.at) : Fade.line(f.x0, f.y0, f.x1, f.y1, colors, f.at), width);
    }

    @Override
    public void dashes(float[] corners, int color, float width, float on, float off) {
        to.dashes(corners, paler(color), width, on, off);
    }

    @Override
    public void masked(Fade f, Figures.Drawing drawing) {
        to.masked(f, p -> drawing.draw(new Faint(p, strength)));
    }

    @Override
    public void bold(boolean on) {
        to.bold(on);
    }

    @Override
    public void text(String s, float left, float middle, float size, int color) {
        to.text(s, left, middle, size, paler(color));
    }

    @Override
    public float textWidth(String s, float size) {
        return to.textWidth(s, size);
    }

    @Override
    public void picture(Picture p, float left, float top, float tone, int ground, float more) {
        to.picture(p, left, top, tone, ground, more * strength);
    }

    @Override
    public void pulled(Picture p, float[] m, float tone, int ground, float more) {
        to.pulled(p, m, tone, ground, more * strength);
    }
}
