/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

/**
 * Makes a small picture from one part of a decoded picture. Only the rows that are needed are touched. When the part is much
 * bigger than the target, each brightness is the middle of four points, which takes out the noise. One thread only.
 */
final class PartReader {
    private static final int SHIFT = 13;

    private int left, top, partW, partH, w, h;
    private boolean mirror;
    /** Where each target column lies in the part, and the same for its colour. */
    private int[] column = {}, colour = {};
    private int colourStep;
    /** Distance of the four points, 0: only one. */
    private int apart;
    private byte[] a = {}, b = {}, u = {}, v = {};
    private boolean fullRange;
    private final int[] light = new int[256];
    private final byte[] grey = new byte[256];
    private int redV, greenU, greenV, blueU;
    /** For 16 bits a point: any value to its limited, shifted bits. The table spares two comparisons for each colour. */
    private static final int LOW = 512;
    private static final short[] RED = new short[4 * LOW], GREEN = new short[4 * LOW], BLUE = new short[4 * LOW];
    /** 16 bits show steps in the sky. A pattern of two by two points, added before the rounding, hides them. */
    private static final int[] PATTERN = {0, 4 << SHIFT, 6 << SHIFT, 2 << SHIFT};

    static {
        for (int i = 0; i < RED.length; i++) {
            int x = Math.max(0, Math.min(255, i - LOW));
            RED[i] = (short) (x >> 3 << 11);
            GREEN[i] = (short) (x >> 2 << 5);
            BLUE[i] = (short) (x >> 3);
        }
    }

    PartReader() {
        range(false);
    }

    void prepare(int left, int top, int partW, int partH, boolean mirror, int w, int h) {
        if (left == this.left && top == this.top && partW == this.partW && partH == this.partH && mirror == this.mirror
                && w == this.w && h == this.h) return;
        if (left < 0 || top < 0 || left % 2 != 0 || partW < 2 || partH < 2 || w < 1 || h < 1) {
            throw new IllegalArgumentException("part");
        }
        this.left = left;
        this.top = top;
        this.partW = partW;
        this.partH = partH;
        this.mirror = mirror;
        this.w = w;
        this.h = h;
        apart = partW * 2 >= w * 3 && partH * 2 >= h * 3 ? 1 : 0;
        column = new int[w];
        colour = new int[w];
        colourStep = 0;
        for (int x = 0; x < w; x++) column[x] = middle(mirror ? w - 1 - x : x, partW, w, apart);
        a = new byte[partW];
        b = new byte[partW];
        u = new byte[partW];
        v = new byte[partW];
    }

    /** The point under the middle of target point i, with room for its neighbour. */
    private static int middle(int i, int from, int to, int room) {
        return Math.min(from - 1 - room, (int) ((2L * i + 1) * from / (2L * to)));
    }

    /** BT.601. Videos say that their brightness goes from 16 to 235, or from 0 to 255. */
    private void range(boolean full) {
        fullRange = full;
        double y = full ? 1 : 255 / 219.0;
        double c = full ? 1 : 255 / 224.0;
        int one = 1 << SHIFT;
        for (int i = 0; i < 256; i++) {
            light[i] = (int) Math.round((full ? i : i - 16) * y * one) + one / 2;
            grey[i] = limit(light[i]);
        }
        redV = (int) Math.round(1.402 * c * one);
        greenU = (int) Math.round(0.344136 * c * one);
        greenV = (int) Math.round(0.714136 * c * one);
        blueU = (int) Math.round(1.772 * c * one);
    }

    private static byte limit(int fixed) {
        int x = fixed >> SHIFT;
        return (byte) (x < 0 ? 0 : Math.min(x, 255));
    }

    private int row(Yuv in, int y) {
        int row = middle(y, partH, h, apart);
        in.luma(top + row, left, partW, a);
        if (apart != 0) in.luma(top + row + 1, left, partW, b);
        return row;
    }

    private int bright(int x) {
        int at = column[x];
        if (apart == 0) return a[at] & 0xFF;
        return (a[at] & 0xFF) + (a[at + 1] & 0xFF) + (b[at] & 0xFF) + (b[at + 1] & 0xFF) + 2 >> 2;
    }

    void grey(Yuv in, byte[] out) {
        grey(in, out, 0, h);
    }

    /** Only these rows of the target. */
    void grey(Yuv in, byte[] out, int from, int until) {
        if (from < 0 || until > h) throw new IllegalArgumentException("rows");
        check(out.length, w * (until - from));
        if (in.fullRange != fullRange) range(in.fullRange);
        int to = 0;
        for (int y = from; y < until; y++) {
            row(in, y);
            for (int x = 0; x < w; x++) out[to++] = grey[bright(x)];
        }
    }

    void rgb(Yuv in, byte[] out) {
        check(out.length, w * h * 3);
        colours(in);
        int to = 0;
        for (int y = 0; y < h; y++) {
            in.chroma(top + row(in, y), left, partW / 2, u, v);
            for (int x = 0; x < w; x++) {
                int l = light[bright(x)];
                int cb = (u[colour[x]] & 0xFF) - 128;
                int cr = (v[colour[x]] & 0xFF) - 128;
                out[to++] = limit(l + redV * cr);
                out[to++] = limit(l - greenU * cb - greenV * cr);
                out[to++] = limit(l + blueU * cb);
            }
        }
    }

    void argb(Yuv in, int[] out) {
        check(out.length, w * h);
        colours(in);
        int to = 0;
        for (int y = 0; y < h; y++) {
            in.chroma(top + row(in, y), left, partW / 2, u, v);
            for (int x = 0; x < w; x++) {
                int l = light[bright(x)];
                int cb = (u[colour[x]] & 0xFF) - 128;
                int cr = (v[colour[x]] & 0xFF) - 128;
                out[to++] = 0xFF000000 | (limit(l + redV * cr) & 0xFF) << 16
                        | (limit(l - greenU * cb - greenV * cr) & 0xFF) << 8 | limit(l + blueU * cb) & 0xFF;
            }
        }
    }

    /** The way for big pictures: no comparison for a point, and the colour only once for the points that share it. */
    void rgb565(Yuv in, short[] out) {
        check(out.length, w * h);
        colours(in);
        if (w == partW && h == partH && w % 2 == 0) {
            whole(in, out);
            return;
        }
        int to = 0;
        for (int y = 0; y < h; y++) {
            in.chroma(top + row(in, y), left, partW / 2, u, v);
            int even = PATTERN[(y & 1) * 2];
            int odd = PATTERN[(y & 1) * 2 + 1];
            int last = -1;
            int red = 0;
            int green = 0;
            int blue = 0;
            for (int x = 0; x < w; x++) {
                int c = colour[x];
                if (c != last) {
                    last = c;
                    int cb = (u[c] & 0xFF) - 128;
                    int cr = (v[c] & 0xFF) - 128;
                    red = redV * cr + (LOW << SHIFT);
                    green = (LOW << SHIFT) - greenU * cb - greenV * cr;
                    blue = blueU * cb + (LOW << SHIFT);
                }
                int extra = (x & 1) == 0 ? even : odd;
                int l = light[bright(x)] + extra;
                // Green has a bit more, so it needs only half of the pattern.
                out[to++] = (short) (RED[l + red >> SHIFT] | GREEN[l - (extra >> 1) + green >> SHIFT] | BLUE[l + blue >> SHIFT]);
            }
        }
    }

    /** The same in the real size: two points at a time, because they share their colour. This is the big live picture. */
    private void whole(Yuv in, short[] out) {
        // Known to the loop itself, which makes it a good deal faster.
        byte[] a = this.a, u = this.u, v = this.v;
        int[] light = this.light;
        short[] reds = RED, greens = GREEN, blues = BLUE;
        int step = colourStep, redV = this.redV, greenU = this.greenU, greenV = this.greenV, blueU = this.blueU;
        // Mirrored, the row is written from its end, and the pattern changes its sides.
        int way = mirror ? -1 : 1;
        for (int y = 0; y < h; y++) {
            in.luma(top + y, left, partW, a);
            in.chroma(top + y, left, partW / 2, u, v);
            int even = PATTERN[(y & 1) * 2 + (mirror ? 1 : 0)];
            int odd = PATTERN[(y & 1) * 2 + (mirror ? 0 : 1)];
            int to = mirror ? (y + 1) * w - 1 : y * w;
            for (int x = 0, c = 0; x < w; x += 2, c += step) {
                int cb = (u[c] & 0xFF) - 128;
                int cr = (v[c] & 0xFF) - 128;
                int red = redV * cr + (LOW << SHIFT);
                int green = (LOW << SHIFT) - greenU * cb - greenV * cr;
                int blue = blueU * cb + (LOW << SHIFT);
                int l = light[a[x] & 0xFF] + even;
                out[to] = (short) (reds[l + red >> SHIFT] | greens[l - (even >> 1) + green >> SHIFT] | blues[l + blue >> SHIFT]);
                to += way;
                l = light[a[x + 1] & 0xFF] + odd;
                out[to] = (short) (reds[l + red >> SHIFT] | greens[l - (odd >> 1) + green >> SHIFT] | blues[l + blue >> SHIFT]);
                to += way;
            }
        }
    }

    private void colours(Yuv in) {
        if (in.fullRange != fullRange) range(in.fullRange);
        if (colourStep == in.step()) return;
        colourStep = in.step();
        for (int x = 0; x < w; x++) colour[x] = Math.min(column[x] / 2, partW / 2 - 1) * colourStep;
    }

    private static void check(int length, int needed) {
        if (length < needed) throw new IllegalArgumentException("picture size");
    }
}
