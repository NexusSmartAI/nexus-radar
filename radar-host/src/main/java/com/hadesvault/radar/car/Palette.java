/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.core.feature.AlertLevel;

/**
 * The colours of the scene around the car in the themes of the launcher, so that another look changes this file only. Blue means
 * that Radar has looked there, amber and red are alerts, grey hatching is not watched. Nothing is green, and in Teal the light is
 * blue too: a full ring in the colour of that theme would read as if all were well. The figures have theirs in {@link Coat}.
 */
enum Palette {
    GRAPHITE(0xFF121214, 0xFF19191B, 0xFFF5F5F7, 0xFFB4B4BA, 0xFF8A8A90, 0xFF525257, 0xFF48484D, 0xFFD5D5DA, 0xFF6AB0FF, 0xFF6DB2FF,
            0xFF4A9BFF),
    DUSK(0xFF0F1419, 0xFF161D23, 0xFFF4F7F9, 0xFFBBC7D0, 0xFF93A2AD, 0xFF44555F, 0xFF3A4953, 0xFFD0DAE1, 0xFF6AB0FF, 0xFF6DB2FF,
            0xFF4A9BFF),
    TEAL(0xFF0E1515, 0xFF141D1E, 0xFFF3F8F7, 0xFFB5C8C5, 0xFF8AA3A0, 0xFF40565A, 0xFF364A4C, 0xFFCFDBDA, 0xFF6FA9D8, 0xFFA9D6F6,
            0xFF6FB4E8);

    /**
     * For the symbols on a small surface: from their light alone a blue-grey. In their own colours an orange bus or a red
     * motorcycle would look like an alert. Four rows for red, green, blue and alpha, as Android wants it.
     */
    static final float[] CALM = {
            0.13f, 0.44f, 0.05f, 0, 60,
            0.14f, 0.46f, 0.05f, 0, 66,
            0.14f, 0.47f, 0.05f, 0, 76,
            0, 0, 0, 1, 0};
    /** On amber and on red. */
    static final int INK = 0xFF231600;
    private static final int[] AMBER = {0xFFFFC867, 0xFFF5A524}, RED = {0xFFFF8A7C, 0xFFE5372B};

    /** The field, from its upper to its lower edge. */
    final int top, bottom;
    final int text, dim;
    /** Lines, hatching and dashes of what is not watched. */
    final int off;
    /** Small plates with words, darker than the keys of the launcher, so that the words can be read at a glance. */
    final int plate, plateLow;
    final int lane;
    /** The light of a view, its arc of the ring, and its lens. */
    final int beam, arc, lens;
    /** Behind a big vehicle. */
    final int shadow;

    Palette(int top, int bottom, int text, int dim, int off, int plate, int plateLow, int lane, int beam, int high, int accent) {
        this.top = top;
        this.bottom = bottom;
        this.text = text;
        this.dim = dim;
        this.off = off;
        this.plate = plate;
        this.plateLow = plateLow;
        this.lane = lane;
        this.beam = beam;
        arc = mix(high, accent, 0.4f);
        lens = mix(high, 0xFFFFFFFF, 0.15f);
        shadow = part(mix(top, 0xFF000000, 0.25f), 0.62f);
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

    /** The same colour, but only so much of it. */
    static int part(int color, float part) {
        return Math.round((color >>> 24) * part) << 24 | color & 0xFFFFFF;
    }
}
