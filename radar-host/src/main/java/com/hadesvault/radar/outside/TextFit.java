/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

/** Text sizes for pictures of any size. A driver cannot read small texts, so a text gets shorter before it gets smaller. */
final class TextFit {
    /** Smallest size of a text, in sp. */
    static final float LEAST_SP = 18;

    private TextFit() {
    }

    /** The size for the usual text of a picture. */
    static float usual(int width, int height, float least) {
        return Math.max(least, Math.min(40, Math.min(width, height) * 0.1f));
    }

    /**
     * @param width of the text in the wanted size
     * @return the biggest size up to the wanted one that fits, 0 when the text does not fit in the least size
     */
    static float size(float width, float room, float wanted, float least) {
        if (width <= room) return wanted;
        float size = wanted * room / width;
        return size >= least ? size : 0;
    }

    /** 18 sp in a picture of a widget, which Android then draws in another size. All in dp, 0 when not known. */
    static float inWidget(int widgetWidth, int widgetHeight, int width, int height, float fontScale) {
        // As in outside_widget.xml: 4 dp on all sides, and the picture has two thirds of the height.
        float across = (widgetWidth - 8f) / width;
        float down = (widgetHeight - 8f) * 2 / 3 / height;
        float scale = widgetWidth <= 8 ? down : Math.min(across, down);
        // Not more than a sixth of the picture, or nothing is seen of it.
        return scale <= 0 ? height / 6f : Math.min(height / 6f, LEAST_SP * fontScale / scale);
    }
}
