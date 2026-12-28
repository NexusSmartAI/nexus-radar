/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import java.util.Collection;

/** Sizes and places of screen parts. Parts are kept in thousandths of the screen, so they fit every capture size. */
public final class ScreenArea {
    /** Enough pixels for one part; more would only cost memory and time. */
    private static final int GOOD_AREA = 640 * 480;
    private static final int STEPS = 8;

    private ScreenArea() {
    }

    /**
     * A new source for a part of the screen, first the whole one.
     *
     * @param known the sources that exist already
     * @return null when there is no free number
     */
    public static SourceConfig create(Collection<SourceConfig> known) {
        for (int n = 1; n <= 99; n++) {
            String id = SourceConfig.SCREEN + n;
            boolean used = false;
            for (SourceConfig c : known) used |= c.id.equals(id);
            if (!used) return new SourceConfig(id);
        }
        return null;
    }

    /** Takes over a frame that the user has drawn, in pixels of a screen of the given size; any two corners. */
    public static void set(SourceConfig c, int x1, int y1, int x2, int y2, int screenW, int screenH) {
        if (screenW < 1 || screenH < 1) return;
        c.partLeft = share(Math.min(x1, x2), screenW);
        c.partTop = share(Math.min(y1, y2), screenH);
        c.partRight = share(Math.max(x1, x2), screenW);
        c.partBottom = share(Math.max(y1, y2), screenH);
        c.checked = false; // Another part shows something else.
        c.anchor = "";
        c.clean();
    }

    private static int share(int pixel, int all) {
        return (int) Math.max(0, Math.min(1000, (pixel * 1000L + all / 2) / all));
    }

    /** @return left, top, width and height of the part in a picture of the whole screen */
    static int[] pixels(SourceConfig c, int width, int height) {
        // Inwards, so that nothing from beside the part gets in.
        int left = up(c.partLeft, width);
        int top = up(c.partTop, height);
        left = Math.min(left, width - 1);
        top = Math.min(top, height - 1);
        int right = Math.max(left + 1, (int) ((long) c.partRight * width / 1000));
        int bottom = Math.max(top + 1, (int) ((long) c.partBottom * height / 1000));
        return new int[]{left, top, right - left, bottom - top};
    }

    private static int up(int share, int all) {
        return (int) (((long) share * all + 999) / 1000);
    }

    /**
     * Size for the picture of the whole screen: as small as possible while each part has enough pixels.
     *
     * @return width in the high and height in the low half; 0 without a screen or parts
     */
    static long captureSize(Iterable<SourceConfig> parts, int screenW, int screenH) {
        if (screenW < 1 || screenH < 1) return 0;
        double need = 0;
        for (SourceConfig c : parts) {
            double area = (c.partRight - c.partLeft) / 1000.0 * screenW * ((c.partBottom - c.partTop) / 1000.0 * screenH);
            need = Math.max(need, Math.min(1, Math.sqrt(GOOD_AREA / Math.max(1, area))));
        }
        if (need == 0) return 0;
        // In steps, so that moving a border does not make a new buffer each time.
        int step = (int) Math.ceil(need * STEPS);
        int w = Math.max(2, screenW * step / STEPS & ~1);
        int h = Math.max(2, screenH * step / STEPS & ~1);
        return (long) w << 32 | h;
    }
}
