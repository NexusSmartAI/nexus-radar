/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import com.hadesvault.radar.core.detect.Tracker;

/**
 * Where the names of the found things stand: above the box, else inside it at its top, below it, or inside at its bottom. A
 * name never leaves the picture and never lies on another one. When there is no room, only the name is left out, not the box.
 * The first box gets its place first, so give the most urgent one first. Takes no memory after the start.
 */
final class NamePlan {
    final float[] left = new float[Tracker.MAX];
    final float[] top = new float[Tracker.MAX];
    final boolean[] shown = new boolean[Tracker.MAX];
    private float height;
    private float margin;
    private float keepRight;
    private float keepBottom;

    /**
     * The upper left corner belongs to the name of the view.
     *
     * @param margin width of the border that an alert draws over the edge of the picture
     */
    void keepFree(float right, float bottom, float margin) {
        this.margin = margin;
        keepRight = right;
        keepBottom = bottom;
    }

    /**
     * All in points of the picture, which begins at 0, 0.
     *
     * @param boxes  left, top, right, bottom for each thing; a box with right <= left gets no name
     * @param widths of the names, with their plates
     * @param height of a plate
     */
    void place(int count, float[] boxes, float[] widths, float height, float width, float pictureHeight) {
        this.height = height;
        for (int i = 0; i < count; i++) {
            shown[i] = false;
            float l = boxes[i * 4];
            float t = boxes[i * 4 + 1];
            float r = boxes[i * 4 + 2];
            float b = boxes[i * 4 + 3];
            float w = widths[i];
            if (r <= l || w > width - 2 * margin || height > pictureHeight - 2 * margin) continue;
            float x = Math.max(margin, Math.min(l, width - margin - w));
            // A second try at the right end of the box.
            float x2 = Math.max(margin, Math.min(r - w, width - margin - w));
            for (int n = 0; n < 8 && !shown[i]; n++) {
                float y = n < 2 ? t - height : n < 4 ? Math.max(margin, t) : n < 6 ? b : Math.min(b, pictureHeight - margin) - height;
                if (y < margin || y + height > pictureHeight - margin) continue;
                left[i] = n % 2 == 0 ? x : x2;
                top[i] = y;
                shown[i] = free(i, widths);
            }
        }
    }

    private boolean free(int i, float[] widths) {
        if (left[i] < keepRight && top[i] < keepBottom) return false;
        for (int k = 0; k < i; k++) {
            if (shown[k] && left[i] < left[k] + widths[k] && left[k] < left[i] + widths[i]
                    && top[i] < top[k] + height && top[k] < top[i] + height) return false;
        }
        return true;
    }
}
