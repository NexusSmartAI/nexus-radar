/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

/**
 * The newest picture of a source, upright and mirrored as the user has chosen. Valid only during the call that hands it
 * over, on the thread of the source. Each method stretches the whole picture to the given size. Reading costs time, so
 * call only what you need. Arrays must hold at least width * height values (times 3 for rgb).
 */
public interface RawFrame {
    /** Upright size of the camera picture; only for its shape. */
    int width();

    int height();

    /** Row by row, red first, 0 to 255. */
    void rgb(byte[] out, int width, int height);

    /** Brightness only, 0 to 255. */
    void grey(byte[] out, int width, int height);

    /** For Bitmap.setPixels, without transparency. */
    void argb(int[] out, int width, int height);
}
