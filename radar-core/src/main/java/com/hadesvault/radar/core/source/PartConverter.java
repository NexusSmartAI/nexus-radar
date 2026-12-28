/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Cuts one part out of a screen picture (four bytes per pixel: red, green, blue, unused) and makes it upright in the
 * wanted size. Pixels outside the part are never read. Memory is reused while the sizes stay the same. One thread only.
 */
final class PartConverter {
    private int row, pixel, left, top, partW, partH, turn, dstW, dstH;
    private boolean mirror;
    // The position in the picture is the sum of a part from the target column and a part from the target row.
    private int[] cols = {}, lines = {};
    private int last;

    /**
     * @param row    bytes from one row to the next
     * @param pixel  bytes from one pixel to the next
     * @param turn   clockwise degrees: 0, 90, 180, 270
     * @param mirror swap left and right after turning
     */
    void prepare(int row, int pixel, int left, int top, int partW, int partH, int turn, boolean mirror, int dstW, int dstH) {
        if (row == this.row && pixel == this.pixel && left == this.left && top == this.top && partW == this.partW
                && partH == this.partH && turn == this.turn && mirror == this.mirror && dstW == this.dstW
                && dstH == this.dstH) {
            return;
        }
        if (row < 1 || pixel < 4 || left < 0 || top < 0 || partW < 1 || partH < 1 || (long) (left + partW) * pixel > row
                || turn < 0 || turn > 270 || turn % 90 != 0 || dstW < 1 || dstH < 1) {
            throw new IllegalArgumentException("picture format");
        }
        this.row = row;
        this.pixel = pixel;
        this.left = left;
        this.top = top;
        this.partW = partW;
        this.partH = partH;
        this.turn = turn;
        this.mirror = mirror;
        this.dstW = dstW;
        this.dstH = dstH;
        last = (top + partH - 1) * row + (left + partW - 1) * pixel;
        boolean side = turn % 180 != 0;
        cols = new int[dstW];
        lines = new int[dstH];
        for (int x = 0; x < dstW; x++) {
            int up = middle(mirror ? dstW - 1 - x : x, side ? partH : partW, dstW);
            cols[x] = side ? line(turn == 90 ? partH - 1 - up : up) : column(turn == 180 ? partW - 1 - up : up);
        }
        for (int y = 0; y < dstH; y++) {
            int up = middle(y, side ? partW : partH, dstH);
            lines[y] = side ? column(turn == 270 ? partW - 1 - up : up) : line(turn == 180 ? partH - 1 - up : up);
        }
    }

    private int column(int x) {
        return (left + x) * pixel;
    }

    private int line(int y) {
        return (top + y) * row;
    }

    /** The source pixel under the middle of target pixel i. */
    private static int middle(int i, int from, int to) {
        return (int) ((2L * i + 1) * from / (2L * to));
    }

    void rgb(ByteBuffer in, byte[] out) {
        ByteBuffer b = check(in, out.length, dstW * dstH * 3);
        int at = 0;
        for (int line : lines) {
            for (int col : cols) {
                int p = b.getInt(line + col);
                out[at++] = (byte) (p >> 24);
                out[at++] = (byte) (p >> 16);
                out[at++] = (byte) (p >> 8);
            }
        }
    }

    void grey(ByteBuffer in, byte[] out) {
        ByteBuffer b = check(in, out.length, dstW * dstH);
        int at = 0;
        for (int line : lines) {
            for (int col : cols) {
                int p = b.getInt(line + col);
                // Weights of BT.601; together 256.
                out[at++] = (byte) ((77 * (p >>> 24) + 150 * (p >> 16 & 0xFF) + 29 * (p >> 8 & 0xFF)) >> 8);
            }
        }
    }

    void argb(ByteBuffer in, int[] out) {
        ByteBuffer b = check(in, out.length, dstW * dstH);
        int at = 0;
        for (int line : lines) {
            for (int col : cols) out[at++] = 0xFF000000 | b.getInt(line + col) >>> 8;
        }
    }

    /** @return the same memory, read with red as the highest byte */
    private ByteBuffer check(ByteBuffer in, int length, int needed) {
        if (last + 4 > in.limit() || length < needed) throw new IllegalArgumentException("picture size");
        return in.duplicate().order(ByteOrder.BIG_ENDIAN);
    }
}
