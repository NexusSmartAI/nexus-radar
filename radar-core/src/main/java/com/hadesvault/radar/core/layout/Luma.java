/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.layout;

/** Brightness of one whole picture of a video, read row by row. Valid only during the call that hands it over. */
public interface Luma {
    int width();

    int height();

    /** @param out gets width() values, 0 to 255 */
    void row(int y, byte[] out);
}
