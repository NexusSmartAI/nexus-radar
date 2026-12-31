/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import com.hadesvault.radar.host.R;

/**
 * The three dark themes of the pages, the same as in NexusDrive. The pages name their colours as in colors.xml, where the first
 * theme stands for everything that Android draws without this class. Amber and red are only for warnings and real faults.
 */
enum Skin {
    GRAPHITE(R.style.Radar_Graphite, new int[]{0xFF1B1B1D, 0xFF303033, 0xFF3F3F43, 0xFF505055, 0xFF444448, 0xFFF5F5F7, 0xFFB4B4BA,
            0xFF6AB0FF},
            new int[]{0xFF212123, 0xFF141416, 0xFF353538, 0xFF2B2B2E, 0xFF46464A, 0xFF38383C, 0xFF55555A, 0xFF4B4B50, 0xFF2C7BE5,
                    0xFF205BA8, 0xFF19191B, 0xFF1F1F21}),
    DUSK(R.style.Radar_Dusk, new int[]{0xFF152130, 0xFF2B3843, 0xFF374650, 0xFF4C5F6C, 0xFF42505B, 0xFFF4F7F9, 0xFFBBC7D0,
            0xFF74B6FF},
            new int[]{0xFF1E2F40, 0xFF0B131B, 0xFF33434F, 0xFF222D37, 0xFF405059, 0xFF33414A, 0xFF526674, 0xFF465763, 0xFF2C7BE5,
                    0xFF205BA8, 0xFF151C23, 0xFF1A232B}),
    TEAL(R.style.Radar_Teal, new int[]{0xFF121F21, 0xFF263637, 0xFF334647, 0xFF445B5E, 0xFF3C4F50, 0xFFF3F8F7, 0xFFB5C8C5,
            0xFF5FD3C8},
            new int[]{0xFF1A2B2E, 0xFF091213, 0xFF2E4042, 0xFF1E2B2C, 0xFF3B4F4F, 0xFF2D3F40, 0xFF4A6265, 0xFF3E5456, 0xFF1B837B,
                    0xFF17655F, 0xFF121C1D, 0xFF182324});

    /** Gradients from the upper to the lower end, for {@link #pair}. */
    static final int GROUND = 0, TILE = 2, RAISED = 4, CHOSEN = 6, MAIN = 8, WELL = 10;

    /** One screen shows one theme, so the pages need not hand it on to every view. Main thread only. */
    private static Skin now = GRAPHITE;

    /** What Android draws by itself: switches, dialogs, bars. */
    final int style;
    private final int[] flat;
    private final int[] pairs;

    Skin(int style, int[] flat, int[] pairs) {
        this.style = style;
        this.flat = flat;
        this.pairs = pairs;
    }

    /** @param name of a theme; the first one for null and for names that this version does not know */
    static Skin of(String name) {
        for (Skin s : values()) if (s.name().equals(name)) return s;
        return GRAPHITE;
    }

    static Skin now() {
        return now;
    }

    static void now(Skin s) {
        now = s;
    }

    /** @param res one of R.color */
    int color(int res) {
        if (res == R.color.background) return flat[0];
        if (res == R.color.surface) return flat[1];
        if (res == R.color.raised) return flat[2];
        if (res == R.color.chosen) return flat[3];
        if (res == R.color.line) return flat[4];
        if (res == R.color.text) return flat[5];
        if (res == R.color.text_dim) return flat[6];
        if (res == R.color.accent) return flat[7];
        if (res == R.color.on_accent) return 0xFFFFFFFF;
        if (res == R.color.warning) return 0xFFFFB340;
        if (res == R.color.danger) return 0xFFFF938A;
        throw new IllegalArgumentException("no colour of the pages");
    }

    /** The gradient of an area that is named by its colour in R.color. */
    int pair(int res) {
        return res == R.color.background ? GROUND : res == R.color.surface ? TILE : res == R.color.raised ? RAISED
                : res == R.color.chosen ? CHOSEN : MAIN;
    }

    /** @param pair one of the constants above */
    int[] gradient(int pair) {
        return new int[]{pairs[pair], pairs[pair + 1]};
    }
}
