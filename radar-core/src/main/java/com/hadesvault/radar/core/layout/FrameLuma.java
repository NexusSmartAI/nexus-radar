/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.layout;

import com.hadesvault.radar.core.source.RawFrame;

/** The brightness of a picture of the recorder, row by row. One for each picture. */
public final class FrameLuma implements Luma {
    private final RawFrame frame;
    private final int width;
    private final int height;

    public FrameLuma(RawFrame frame) {
        this.frame = frame;
        width = frame.width();
        height = frame.height();
    }

    @Override
    public int width() {
        return width;
    }

    @Override
    public int height() {
        return height;
    }

    @Override
    public void row(int y, byte[] out) {
        if (!frame.greyRows(out, y, y + 1)) throw new IllegalStateException("rows");
    }
}
