/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

/**
 * The colours of the drawn things in the themes of the launcher. All of others look alike, so that a colour never seems to mean
 * something; the own car is the only white one, and amber and red are for alerts alone.
 */
enum Coat {
    GRAPHITE(0xFFA6A7AD, 0xFF707177, 0xFF2A2A2E, 0xFFBEBFC4, 0xFF19191B, 0xFFF5F5F7),
    DUSK(0xFFA2ABB3, 0xFF6B757E, 0xFF222B33, 0xFFBAC3CA, 0xFF161D23, 0xFFF4F7F9),
    TEAL(0xFFA0ABAB, 0xFF697575, 0xFF1F2A2B, 0xFFB8C3C3, 0xFF141D1E, 0xFFF3F8F7);

    /** Around the figure of an alert, dark on amber and on red. */
    static final int INK = 0xFF231600;
    /** The parts of one figure. */
    static final class Colors {
        /** Where light falls on it, its upper and its lower side. */
        final int shine, upper, lower;
        /** Its windows, dark and where they mirror something. */
        final int glass, mirror;
        /** Lines and small dark parts, and its lamps. */
        final int dark, lamp;

        Colors(int shine, int upper, int lower, int glass, int mirror, int dark, int lamp) {
            this.shine = shine;
            this.upper = upper;
            this.lower = lower;
            this.glass = glass;
            this.mirror = mirror;
            this.dark = dark;
            this.lamp = lamp;
        }
    }

    static final Colors OWN = new Colors(0xFFFFFFFF, 0xFFF1F2F5, 0xFF9FA3AC, 0xFF0E1013, 0xFF4B515B, 0xFF6D727C, 0xFFFFFFFF);
    static final Colors AMBER = new Colors(0xFFFFE9BE, 0xFFFFCB6B, 0xFFD3850B, 0xFF2B1A00, 0xFF7A4E08, 0xFF8A5500, 0xFFFFF6E0);
    static final Colors RED = new Colors(0xFFFFC9C2, 0xFFFF7466, 0xFFB92A20, 0xFF2B0502, 0xFF7A1D14, 0xFF7A120B, 0xFFFFE9E6);

    /** What a figure that is less important is mixed with, see {@link Pen#picture}. */
    final int ground;
    /** Of the dashed outline, the pale patch and the trail. */
    final int light;
    final Colors others;

    Coat(int upper, int lower, int dark, int shine, int ground, int light) {
        this.ground = ground;
        this.light = light;
        others = new Colors(mix(shine, 0xFFFFFFFF, 0.55f), mix(upper, 0xFFFFFFFF, 0.24f), mix(lower, 0xFF000000, 0.02f),
                mix(dark, 0xFF000000, 0.45f), mix(dark, lower, 0.42f), mix(dark, 0xFF000000, 0.3f), 0xFFFFFFFF);
    }

    /** @param theme its name in the launcher; the first one for null and for names that this version does not know */
    static Coat of(String theme) {
        for (Coat c : values()) if (c.name().equals(theme)) return c;
        return GRAPHITE;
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
