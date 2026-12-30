/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.source.SourceConfig;

import java.util.List;

/**
 * Where the floating window stands. It must not cover a part of the screen that Radar itself is reading, because Android
 * makes our window black in the capture.
 */
final class WindowSpot {
    private WindowSpot() {
    }

    /**
     * The factory reversing view may be on the screen. The driver's choice counts too, because a player can show that view
     * without using an Android camera.
     */
    static boolean reversing(boolean takenAway, Motion.Choice choice) {
        return takenAway || choice == Motion.Choice.REVERSING;
    }

    /**
     * Adds what Radar reads for this source: the screen part and its fixed place, which can lie beside the part. A window
     * over the fixed place would make Radar believe that the 360 picture is gone.
     */
    static void keepFree(List<int[]> parts, SourceConfig c, int screenWidth, int screenHeight) {
        if (!c.isScreen()) return;
        for (SourceConfig a : new SourceConfig[]{c, c.anchorArea()}) {
            parts.add(new int[]{a.partLeft * screenWidth / 1000, a.partTop * screenHeight / 1000,
                    a.partRight * screenWidth / 1000, a.partBottom * screenHeight / 1000});
        }
    }

    /**
     * @param parts left, top, right, bottom of each read part, in pixels
     * @return x in the high and y in the low half; the wanted place if possible, else a free corner, or -1 for none
     */
    static long place(int x, int y, int width, int height, int screenWidth, int screenHeight, List<int[]> parts) {
        int maxX = Math.max(0, screenWidth - width);
        int maxY = Math.max(0, screenHeight - height);
        int[][] tries = {{Math.max(0, Math.min(maxX, x)), Math.max(0, Math.min(maxY, y))},
                {maxX, maxY}, {0, maxY}, {maxX, 0}, {0, 0}};
        for (int[] t : tries) {
            boolean free = true;
            for (int[] p : parts) {
                free &= t[0] >= p[2] || t[0] + width <= p[0] || t[1] >= p[3] || t[1] + height <= p[1];
            }
            if (free) return (long) t[0] << 32 | t[1];
        }
        return -1;
    }
}
