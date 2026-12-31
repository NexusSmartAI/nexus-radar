/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.nio.Buffer;
import java.nio.ByteBuffer;

/**
 * How a decoded picture lies in the memory (YUV 4:2:0). The decoders of the makers have ways of their own. Rows are copied
 * out as a whole, because reading single values from the memory of a decoder is slow. One thread only.
 */
final class Yuv {
    // Values of MediaCodecInfo.CodecCapabilities.
    static final int PLANAR = 19, PACKED_PLANAR = 20, SEMI = 21, PACKED_SEMI = 39, FLEXIBLE = 0x7F420888;
    // MediaTek: planes with V first, and tiles of 16 x 32. Written from what is known in public; not tried on a player.
    static final int MTK_YV12 = 0x7F000200, MTK_TILES = 0x7F000001;
    private static final int TILE_W = 16, TILE_H = 32, TILE = TILE_W * TILE_H;

    private ByteBuffer y;
    private ByteBuffer u;
    private ByteBuffer v;
    private int yAt, uAt, vAt;
    private int yRow, uvRow, uvPixel;
    private int left, top;
    private boolean tiles;
    boolean fullRange;

    /** Planes as Android describes them. @param left and top: where the visible picture begins */
    void planes(ByteBuffer y, int yRow, ByteBuffer u, ByteBuffer v, int uvRow, int uvPixel, int left, int top) {
        this.y = y;
        this.u = u;
        this.v = v;
        yAt = uAt = vAt = 0;
        this.yRow = yRow;
        this.uvRow = uvRow;
        this.uvPixel = uvPixel;
        this.left = left;
        this.top = top;
        tiles = false;
    }

    /**
     * One piece of memory in a form that only its number describes.
     *
     * @param at     where it begins
     * @param stride bytes of a row
     * @param slice  rows of the brightness, with the invisible ones
     * @return false when the form is not known; then nothing may be shown
     */
    boolean memory(ByteBuffer all, int at, int size, int form, int stride, int slice, int left, int top) {
        if (stride < 2 || slice < 2 || (long) stride * slice * 3 / 2 > (long) size + stride) return false;
        y = u = v = all;
        yAt = at;
        yRow = stride;
        int after = at + stride * slice;
        int quarter = stride / 2 * ((slice + 1) / 2);
        tiles = form == MTK_TILES;
        this.left = left;
        this.top = top;
        switch (form) {
            case PLANAR:
            case PACKED_PLANAR:
            case MTK_YV12:
                uvRow = stride / 2;
                uvPixel = 1;
                uAt = form == MTK_YV12 ? after + quarter : after;
                vAt = form == MTK_YV12 ? after : after + quarter;
                return true;
            case SEMI:
            case PACKED_SEMI:
            case MTK_TILES:
                uvRow = stride;
                uvPixel = 2;
                uAt = after;
                vAt = after + 1;
                return !tiles || stride % TILE_W == 0 && slice % TILE_H == 0 && left == 0 && top == 0;
            default:
                return false;
        }
    }

    /** It lies in tiles, so reading rows is slow. */
    boolean tiles() {
        return tiles;
    }

    /** From one U value to the next in the rows of {@link #chroma}. */
    int step() {
        return uvPixel;
    }

    /** Brightness of a part of one row. */
    void luma(int row, int column, int count, byte[] out) {
        if (tiles) tiles(yAt, row, column, count, TILE_H, out);
        else copy(y, yAt + (top + row) * yRow + left + column, count, out);
    }

    /**
     * Colours of a part of one row.
     *
     * @param row    of the brightness
     * @param column of the brightness, even
     * @param count  values of U and of V
     */
    void chroma(int row, int column, int count, byte[] outU, byte[] outV) {
        int length = (count - 1) * uvPixel + 1;
        if (tiles) {
            tiles(uAt, row / 2, column, count * 2, TILE_H / 2, outU);
            for (int i = 0; i < length; i += 2) outV[i] = outU[i + 1];
            return;
        }
        int at = (top + row) / 2 * uvRow + (left + column) / 2 * uvPixel;
        copy(u, uAt + at, length, outU);
        copy(v, vAt + at, length, outV);
    }

    private static void copy(ByteBuffer from, int at, int count, byte[] out) {
        ((Buffer) from).position(at); // The cast: Android 8 does not have the newer form of this call.
        from.get(out, 0, count);
    }

    /** @param height rows of a tile; the ones of the colours are half as high */
    private void tiles(int from, int row, int column, int count, int height, byte[] out) {
        int size = height == TILE_H ? TILE : TILE / 2;
        int line = from + row / height * (yRow / TILE_W) * size + row % height * TILE_W;
        int done = 0;
        while (done < count) {
            int in = (column + done) % TILE_W;
            int n = Math.min(TILE_W - in, count - done);
            ((Buffer) y).position(line + (column + done) / TILE_W * size + in);
            y.get(out, done, n);
            done += n;
        }
    }
}
