/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.core.feature.AlertLevel;

/**
 * The colours of the drawing in the themes of the launcher, so that another look changes this file only. Blue means that Radar has
 * looked there, amber and red are alerts, hatching is not watched. Nothing is green, and in Teal the road, the vehicles and the
 * light are not teal either: a full halo in the colour of that theme would read as if all were well. The own car is the only white one.
 */
enum Palette {
    GRAPHITE(0xFF121214, 0xFF19191B, 0xFF5A9CF0, 0xFF121214, 0xFF19191B, 0xFF2C2C2F, 0xFFF5F5F7, 0xFFB4B4BA, 0xFFC6C7CC, 0xFF85868D, 0xFF2A2A2E),
    DUSK(0xFF0F1419, 0xFF161D23, 0xFF5A9CF0, 0xFF0F1419, 0xFF161D23, 0xFF26313A, 0xFFF4F7F9, 0xFFBBC7D0, 0xFFC0C9D1, 0xFF7C8892, 0xFF222B33),
    /** Only the field around the road has its colour. */
    TEAL(0xFF0E1515, 0xFF141D1E, 0xFF6FA9D8, 0xFF121214, 0xFF19191B, 0xFF2C2C2F, 0xFFF5F5F7, 0xFFB4B4BA, 0xFFC6C7CC, 0xFF85868D, 0xFF2A2A2E);

    private static final int WHITE = 0xFFFFFFFF, BLACK = 0xFF000000;
    /** On amber and on red. */
    static final int INK = 0xFF231600;
    /** The light line around a danger. */
    static final int RING = 0xFFFFF0E8;
    private static final int[] AMBER = {0xFFFFC867, 0xFFF5A524}, RED = {0xFFFF8A7C, 0xFFE5372B};

    /** The field, from its upper to its lower edge. */
    final int top, bottom;
    /** Radar has looked there. */
    final int blue;
    /** Dark places of the scene, and its plates. */
    final int night, tile;
    final int text, dim;
    /** Vehicles: near and bright, far or in the shade, and their windows. */
    final int bright, shade, dark;
    final int road, light, verge;

    Palette(int top, int bottom, int blue, int night, int low, int tile, int text, int dim, int bright, int shade, int dark) {
        this.top = top;
        this.bottom = bottom;
        this.blue = blue;
        this.night = night;
        this.tile = tile;
        this.text = text;
        this.dim = dim;
        this.bright = bright;
        this.shade = shade;
        this.dark = dark;
        road = mix(low, tile, 0.6f);
        light = mix(tile, WHITE, 0.045f);
        verge = mix(night, tile, 0.78f);
    }

    /** @param theme its name in the launcher; the first one for null and for names that this version does not know */
    static Palette of(String theme) {
        for (Palette p : values()) if (p.name().equals(theme)) return p;
        return GRAPHITE;
    }

    /** Amber or red, from the light to the strong one. */
    static int[] alert(AlertLevel level) {
        return level == AlertLevel.DANGER ? RED : AMBER;
    }

    /** @param part 0 only the first colour, 1 only the second */
    static int mix(int a, int b, float part) {
        int sum = 0xFF;
        for (int i = 16; i >= 0; i -= 8) {
            int x = a >> i & 255;
            sum = sum << 8 | Math.round(x + ((b >> i & 255) - x) * part);
        }
        return sum;
    }

    /** The same colour with so much of its light, 0 to 1. */
    static int dull(int color, float light) {
        return mix(BLACK, color, light);
    }

    /** The same colour, but only so much of it. */
    static int part(int color, float part) {
        return Math.round((color >>> 24) * part) << 24 | color & 0xFFFFFF;
    }
}
