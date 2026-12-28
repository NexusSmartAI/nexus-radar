/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import android.media.Image;

/** The current picture of one camera. Camera thread only; keeps a few converters, because each target size has its own. */
final class CameraFrame implements RawFrame {
    private static final int CONVERTERS = 4;

    private final FrameConverter[] converters = new FrameConverter[CONVERTERS];
    private final long[] sizes = new long[CONVERTERS];
    private int next;
    private Image image;
    private int turn;
    private boolean mirror;

    /** @param image null when the picture is not valid any more */
    void set(Image image, int turn, boolean mirror) {
        this.image = image;
        this.turn = turn;
        this.mirror = mirror;
    }

    @Override
    public int width() {
        return turn % 180 == 0 ? image.getWidth() : image.getHeight();
    }

    @Override
    public int height() {
        return turn % 180 == 0 ? image.getHeight() : image.getWidth();
    }

    @Override
    public void rgb(byte[] out, int width, int height) {
        Image.Plane[] p = image.getPlanes();
        converter(p, width, height).convert(p[0].getBuffer(), p[1].getBuffer(), p[2].getBuffer(), out);
    }

    @Override
    public void grey(byte[] out, int width, int height) {
        Image.Plane[] p = image.getPlanes();
        converter(p, width, height).grey(p[0].getBuffer(), out);
    }

    @Override
    public void argb(int[] out, int width, int height) {
        Image.Plane[] p = image.getPlanes();
        converter(p, width, height).argb(p[0].getBuffer(), p[1].getBuffer(), p[2].getBuffer(), out);
    }

    private FrameConverter converter(Image.Plane[] p, int width, int height) {
        long size = (long) width << 32 | height;
        int at = 0;
        while (at < CONVERTERS && (converters[at] == null || sizes[at] != size)) at++;
        if (at == CONVERTERS) {
            at = next;
            next = (next + 1) % CONVERTERS;
            if (converters[at] == null) converters[at] = new FrameConverter();
            sizes[at] = size;
        }
        converters[at].prepare(image.getWidth(), image.getHeight(), p[0].getRowStride(), p[0].getPixelStride(),
                p[1].getRowStride(), p[1].getPixelStride(), turn, mirror, width, height);
        return converters[at];
    }
}
