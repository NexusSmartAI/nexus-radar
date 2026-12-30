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

    /** When the picture was taken, at the latest, on SystemClock.elapsedRealtime(); 0 when nobody knows. */
    default long takenMs() {
        return 0;
    }

    /** Row by row, red first, 0 to 255. */
    void rgb(byte[] out, int width, int height);

    /** Brightness only, 0 to 255. */
    void grey(byte[] out, int width, int height);

    /** For Bitmap.setPixels, without transparency. */
    void argb(int[] out, int width, int height);

    /**
     * For a bitmap of the form RGB_565, which needs half of the memory and of the way to the screen.
     *
     * @return false when this source cannot do it; then nothing was written, and {@link #argb} is left
     */
    default boolean rgb565(short[] out, int width, int height) {
        return false;
    }

    /**
     * Brightness of some rows in the real size of the picture, which spares the reading of all others.
     *
     * @param from the first row; to: the one after the last
     * @return false when this source cannot do it; then nothing was written
     */
    default boolean greyRows(byte[] out, int from, int to) {
        return false;
    }
}
