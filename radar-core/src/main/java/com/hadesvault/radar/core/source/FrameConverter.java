/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import java.nio.ByteBuffer;

/**
 * Turns a YUV 4:2:0 camera picture into a small upright RGB picture. The whole picture is stretched to the target,
 * so a box in shares of the target is the same box in shares of the camera picture.
 * All memory is reused as long as the sizes stay the same. One thread only.
 */
public final class FrameConverter {
    private int srcW, srcH, dstW, dstH, turn, yRow, yPixel, uvRow, uvPixel;
    private boolean mirror;
    // The position in a plane is the sum of a part from the target column and a part from the target row.
    private int[] yCol = {}, yLine = {}, uvCol = {}, uvLine = {};

    /**
     * @param turn   clockwise degrees that make the picture upright: 0, 90, 180, 270
     * @param mirror swap left and right after turning
     */
    public void prepare(int srcW, int srcH, int yRow, int yPixel, int uvRow, int uvPixel, int turn, boolean mirror,
            int dstW, int dstH) {
        if (srcW == this.srcW && srcH == this.srcH && yRow == this.yRow && yPixel == this.yPixel
                && uvRow == this.uvRow && uvPixel == this.uvPixel && turn == this.turn && mirror == this.mirror
                && dstW == this.dstW && dstH == this.dstH) {
            return;
        }
        if (srcW < 1 || srcH < 1 || dstW < 1 || dstH < 1 || yRow < 1 || yPixel < 1 || uvRow < 1 || uvPixel < 1
                || turn < 0 || turn > 270 || turn % 90 != 0) {
            throw new IllegalArgumentException("picture format");
        }
        this.srcW = srcW;
        this.srcH = srcH;
        this.yRow = yRow;
        this.yPixel = yPixel;
        this.uvRow = uvRow;
        this.uvPixel = uvPixel;
        this.turn = turn;
        this.mirror = mirror;
        this.dstW = dstW;
        this.dstH = dstH;
        boolean side = turn % 180 != 0;
        int upW = side ? srcH : srcW;
        int upH = side ? srcW : srcH;
        yCol = new int[dstW];
        uvCol = new int[dstW];
        yLine = new int[dstH];
        uvLine = new int[dstH];
        for (int x = 0; x < dstW; x++) {
            int up = middle(mirror ? dstW - 1 - x : x, upW, dstW);
            if (side) fill(yCol, uvCol, x, false, turn == 90 ? srcH - 1 - up : up);
            else fill(yCol, uvCol, x, true, turn == 180 ? srcW - 1 - up : up);
        }
        for (int y = 0; y < dstH; y++) {
            int up = middle(y, upH, dstH);
            if (side) fill(yLine, uvLine, y, true, turn == 270 ? srcW - 1 - up : up);
            else fill(yLine, uvLine, y, false, turn == 180 ? srcH - 1 - up : up);
        }
    }

    /** The source pixel under the middle of target pixel i. */
    private static int middle(int i, int from, int to) {
        return (int) ((2L * i + 1) * from / (2L * to));
    }

    private void fill(int[] luma, int[] chroma, int i, boolean column, int at) {
        luma[i] = at * (column ? yPixel : yRow);
        chroma[i] = at / 2 * (column ? uvPixel : uvRow);
    }

    /** Uses absolute positions only; the buffers' own positions do not matter. */
    public void convert(ByteBuffer y, ByteBuffer u, ByteBuffer v, byte[] rgb) {
        check(y, u, v, rgb.length, dstW * dstH * 3);
        int out = 0;
        for (int row = 0; row < dstH; row++) {
            int yBase = yLine[row];
            int uvBase = uvLine[row];
            for (int col = 0; col < dstW; col++) {
                // Full range BT.601, which Android cameras use, in 16 bit fixed point.
                int luma = ((y.get(yBase + yCol[col]) & 0xFF) << 16) + 0x8000;
                int cb = (u.get(uvBase + uvCol[col]) & 0xFF) - 128;
                int cr = (v.get(uvBase + uvCol[col]) & 0xFF) - 128;
                rgb[out++] = limit(luma + 91881 * cr);
                rgb[out++] = limit(luma - 22554 * cb - 46802 * cr);
                rgb[out++] = limit(luma + 116130 * cb);
            }
        }
    }

    /** The same picture as 0xFFRRGGBB. */
    public void argb(ByteBuffer y, ByteBuffer u, ByteBuffer v, int[] argb) {
        check(y, u, v, argb.length, dstW * dstH);
        int out = 0;
        for (int row = 0; row < dstH; row++) {
            int yBase = yLine[row];
            int uvBase = uvLine[row];
            for (int col = 0; col < dstW; col++) {
                int luma = ((y.get(yBase + yCol[col]) & 0xFF) << 16) + 0x8000;
                int cb = (u.get(uvBase + uvCol[col]) & 0xFF) - 128;
                int cr = (v.get(uvBase + uvCol[col]) & 0xFF) - 128;
                argb[out++] = 0xFF000000 | (limit(luma + 91881 * cr) & 0xFF) << 16
                        | (limit(luma - 22554 * cb - 46802 * cr) & 0xFF) << 8 | limit(luma + 116130 * cb) & 0xFF;
            }
        }
    }

    /** Brightness only. */
    public void grey(ByteBuffer y, byte[] grey) {
        if ((srcH - 1) * yRow + (srcW - 1) * yPixel >= y.limit() || grey.length < dstW * dstH) {
            throw new IllegalArgumentException("picture size");
        }
        int out = 0;
        for (int row = 0; row < dstH; row++) {
            int base = yLine[row];
            for (int col = 0; col < dstW; col++) grey[out++] = y.get(base + yCol[col]);
        }
    }

    private void check(ByteBuffer y, ByteBuffer u, ByteBuffer v, int length, int needed) {
        int lastY = (srcH - 1) * yRow + (srcW - 1) * yPixel;
        int lastUv = (srcH - 1) / 2 * uvRow + (srcW - 1) / 2 * uvPixel;
        if (lastY >= y.limit() || lastUv >= u.limit() || lastUv >= v.limit() || length < needed) {
            throw new IllegalArgumentException("picture size");
        }
    }

    private static byte limit(int fixed) {
        int v = fixed >> 16;
        return (byte) (v < 0 ? 0 : Math.min(v, 255));
    }
}
