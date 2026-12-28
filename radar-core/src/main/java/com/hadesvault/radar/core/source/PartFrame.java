/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import java.nio.ByteBuffer;

/** The part of the current screen picture that belongs to one source. Screen thread only. */
final class PartFrame implements RawFrame {
    private static final int CONVERTERS = 4;

    private final PartConverter[] converters = new PartConverter[CONVERTERS];
    private final long[] sizes = new long[CONVERTERS];
    private int next;
    private ByteBuffer picture;
    private int row;
    private int pixel;
    private int[] part;
    private int turn;
    private boolean mirror;

    /** @param picture the whole screen; it stays valid only until {@link #end} */
    void set(ByteBuffer picture, int row, int pixel, int width, int height, SourceConfig c) {
        this.picture = picture;
        this.row = row;
        this.pixel = pixel;
        part = ScreenArea.pixels(c, width, height);
        turn = c.turn;
        mirror = c.mirror;
    }

    void end() {
        picture = null;
    }

    @Override
    public int width() {
        return turn % 180 == 0 ? part[2] : part[3];
    }

    @Override
    public int height() {
        return turn % 180 == 0 ? part[3] : part[2];
    }

    @Override
    public void rgb(byte[] out, int width, int height) {
        converter(width, height).rgb(picture, out);
    }

    @Override
    public void grey(byte[] out, int width, int height) {
        converter(width, height).grey(picture, out);
    }

    @Override
    public void argb(int[] out, int width, int height) {
        converter(width, height).argb(picture, out);
    }

    private PartConverter converter(int width, int height) {
        if (picture == null) throw new IllegalStateException("picture is over");
        long size = (long) width << 32 | height;
        int at = 0;
        while (at < CONVERTERS && (converters[at] == null || sizes[at] != size)) at++;
        if (at == CONVERTERS) {
            at = next;
            next = (next + 1) % CONVERTERS;
            if (converters[at] == null) converters[at] = new PartConverter();
            sizes[at] = size;
        }
        converters[at].prepare(row, pixel, part[0], part[1], part[2], part[3], turn, mirror, width, height);
        return converters[at];
    }
}
