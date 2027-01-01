/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

/**
 * The signs of who has no body of metal around him, and of what lies on the road: a round one with a person or a paw, and a star with
 * eight points. Also the badge of an alert. All have their middle at 0, 0; one unit is a pixel. No Android classes.
 */
final class Signs {
    private static final int WHITE = 0xFFFFFFFF, BLACK = 0xFF000000;
    /** Of the line around a sign, as a share of its size. */
    private static final float LINE = 0.15f;
    /** So much room a sign needs around its middle, as a share of its size. */
    static final float ROOM = 1.6f;
    static final float[] CAMERA = {4, -2, 11, -6, 11, 6, 4, 2};
    private static final float[] CROSSED = {-11, -11, 10, 11};
    /** Toes of the paw: to the right, up. */
    private static final float[] TOES = {-0.45f, 0.06f, -0.18f, 0.4f, 0.18f, 0.4f, 0.45f, 0.06f};

    private Signs() {
    }

    /** @param level 0 grey, 1 careful, 2 danger. @param broken its side is not watched now, or it is only expected there */
    static void sign(Pen p, Palette look, Form f, int level, boolean broken, float r) {
        boolean star = f == Form.THING || f == Form.MOVED;
        float line = LINE * r;
        int[] c = level == 0 ? null : Palette.alert(level == 2 ? AlertLevel.DANGER : AlertLevel.WARNING);
        int light = Palette.mix(look.bright, WHITE, 0.45f);
        int ink = level == 0 ? light : Palette.INK;
        float[] form = star ? star(r * 1.07f, r * 0.72f) : ring(r);
        if (f == Form.MOVED) for (int s = -1; s <= 1; s += 2) moved(p, s, r, ink == light ? light : c[0], line);
        float dark = level == 0 ? line + 5 * r / 28 : line * (level == 2 ? 4.4f : 3.4f);
        int around = level == 0 ? Palette.part(BLACK, 0.55f) : Palette.INK;
        p.area(form, around, dark);
        if (level > 0) p.area(form, level == 2 ? Palette.RING : Palette.mix(c[0], WHITE, 0.35f), line * (level == 2 ? 2.9f : 1.7f));
        p.area(form, Fade.line(0, -r, 0, r, level == 0 ? new int[]{Palette.mix(look.tile, look.text, 0.16f), look.dark} : c, 0, 1), 0);
        if (broken) p.dashes(form, light, line, 0.34f * r, 0.27f * r);
        else p.area(form, ink, level == 0 ? line : line / 2);
        if (!star) inside(p, f, r * (level == 0 ? 1 : 1.04f), ink);
    }

    /** Two short bends beside the star. */
    private static void moved(Pen p, int side, float r, int color, float line) {
        for (int i = 0; i < 4; i++) {
            double a = Math.toRadians(-30 + 20 * i);
            double b = Math.toRadians(-10 + 20 * i);
            if (i == 3) break;
            p.area(new float[]{side * 1.42f * r * (float) Math.cos(a), 1.42f * r * (float) Math.sin(a), side * 1.42f * r * (float) Math.cos(b),
                    1.42f * r * (float) Math.sin(b)}, color, line);
        }
    }

    private static void inside(Pen p, Form f, float r, int color) {
        if (f == Form.ANIMAL) {
            p.oval(0, r * 0.24f, r * 0.36f, r * 0.28f, color, 0);
            for (int i = 0; i < TOES.length; i += 2) p.circle(r * TOES[i], -r * TOES[i + 1], r * 0.14f, color, 0);
            return;
        }
        p.circle(0, -r * 0.36f, r * 0.235f, color, 0);
        // Shoulders, round above.
        int steps = 12;
        float[] c = new float[2 * (steps + 3)];
        for (int i = 0; i <= steps; i++) {
            double at = Math.PI + Math.PI * i / steps;
            c[2 * i] = r * 0.42f * (float) Math.cos(at);
            c[2 * i + 1] = r * 0.25f + r * 0.3f * (float) Math.sin(at);
        }
        c[2 * steps + 2] = r * 0.42f;
        c[2 * steps + 4] = -r * 0.42f;
        c[2 * steps + 3] = c[2 * steps + 5] = r * 0.58f;
        p.area(c, color, 0);
    }

    static float[] star(float out, float in) {
        float[] c = new float[32];
        for (int i = 0; i < 16; i++) {
            float r = i % 2 == 0 ? out : in;
            c[2 * i] = r * (float) Math.sin(i * Math.PI / 8);
            c[2 * i + 1] = -r * (float) Math.cos(i * Math.PI / 8);
        }
        return c;
    }

    private static float[] ring(float r) {
        float[] c = new float[96];
        for (int i = 0; i < 48; i++) {
            c[2 * i] = r * (float) Math.cos(i * Math.PI / 24);
            c[2 * i + 1] = r * (float) Math.sin(i * Math.PI / 24);
        }
        return c;
    }

    /** The mark on the road where the figure really stands. @param thin only its line, close to the swelling halo */
    static void foot(Pen p, Palette look, int level, boolean thin, float rx, float ry, float size) {
        if (!thin) p.oval(0, 1, rx * 1.3f, ry * 1.3f, Palette.part(BLACK, 0.45f), 0);
        int color = level == 0 ? Palette.part(look.text, 0.85f) : Palette.alert(level == 2 ? AlertLevel.DANGER : AlertLevel.WARNING)[0];
        p.oval(0, 0, rx, ry, color, (level == 0 || thin ? 2.2f : 3.4f) * size);
    }

    /** A crossed-out camera: nobody watches there. @param size half of it */
    static void camera(Pen p, float x, float y, float size, int color, int ground) {
        p.push(x, y, size / 12, 0);
        p.box(-12, -7, 4, 7, 3, color, 2.3f);
        p.area(CAMERA, color, 2.3f);
        p.area(CROSSED, ground, 7);
        p.area(CROSSED, color, 2.4f);
        p.pop();
    }

    /** Careful is round, danger has eight corners; the arrow says where. @param side null when nobody knows */
    static void badge(Pen p, float x, float y, float r, Place side, boolean danger, int ground, int ink) {
        if (danger) {
            float[] c = new float[16];
            for (int i = 0; i < 8; i++) {
                c[2 * i] = x + r * 1.07f * (float) Math.cos((i + 0.5) * Math.PI / 4);
                c[2 * i + 1] = y + r * 1.07f * (float) Math.sin((i + 0.5) * Math.PI / 4);
            }
            p.area(c, ground, 0);
        } else {
            p.circle(x, y, r, ground, 0);
        }
        p.push(x, y, r, side == Place.RIGHT ? 90 : side == Place.REAR ? 180 : side == Place.LEFT ? 270 : 0);
        if (side == null) {
            p.area(new float[]{0, -0.5f, 0, 0.1f}, ink, 0.21f);
            p.circle(0, 0.48f, 0.13f, ink, 0);
        } else {
            p.area(new float[]{0, 0.52f, 0, -0.48f}, ink, 0.21f);
            p.area(new float[]{-0.43f, -0.07f, 0, -0.52f}, ink, 0.21f);
            p.area(new float[]{0.43f, -0.07f, 0, -0.52f}, ink, 0.21f);
        }
        p.pop();
    }
}
