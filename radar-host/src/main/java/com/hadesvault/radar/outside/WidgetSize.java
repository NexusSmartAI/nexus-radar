/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

/** What fits into the widget. */
final class WidgetSize {
    final boolean picture;
    final boolean last;

    private WidgetSize(boolean picture, boolean last) {
        this.picture = picture;
        this.last = last;
    }

    /** @param height in dp, 0 when the launcher does not tell it */
    static WidgetSize of(int height) {
        // With a picture, the texts get the lower third.
        return new WidgetSize(height >= 150, height >= 64);
    }
}
