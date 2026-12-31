/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import com.hadesvault.radar.core.source.RawFrame;

import java.util.Arrays;

/**
 * Makes the strip of a {@link WideView} straight from the picture of the decoder, without the colour picture in between: only
 * what the strip shows is read, and only its points get a colour. It saves about half of the time. For pictures of twice the
 * size that WideView reads, as those of the first player are; each brightness is the middle of four points there too.
 *
 * <p>The first strip is compared with that of the usual way. When they differ, this way is closed for good; else only when it
 * goes wrong again and again, because a decoder can fail once and work again. For one view; one thread at a time.
 */
public final class DirectMap {
    private static final int FROM_W = WideView.FROM_W, FROM_H = WideView.FROM_H, W = WideView.W, H = WideView.H;
    /**
     * Mean difference to the usual way, of 255, in squares of so many points. Single points differ by up to 11 in real pictures,
     * because the usual way reads half a point beside the middle; squares by 1 to 2.4, and by 18 or more when a side is wrong.
     */
    private static final int MOST_DIFFERENT = 6, SQUARE = 8;
    private static final int SHIFT = 13;
    /** Bytes from one colour value to the next: planes of their own, or U and V in turns. */
    private static final int MOST_STEP = 2;

    /** So many faults in a row close it. */
    private static final int MOST_FAULTS = 3;

    private final WideView view;
    private boolean checked;
    private boolean off;
    private int faults;
    /** Which part of each row of the half-size picture the strip needs; from FROM_W on: nothing. Null before the first picture. */
    private int[] from, to;
    /** Brightness and colours of the picture in half its size. */
    private byte[] light, blue, red;
    private byte[] a, b, u, v;
    private final int[] bright = new int[256];
    private boolean fullRange;
    private int redV, greenU, greenV, blueU;

    public DirectMap(WideView view) {
        this.view = view;
    }

    /** {@link #fill} has thrown. */
    public void failed() {
        if (++faults >= MOST_FAULTS) close();
    }

    /** It is not used again. */
    public void close() {
        off = true;
        from = to = null;
        light = blue = red = a = b = u = v = null;
    }

    /**
     * @param strip gets nearly the same as from {@link WideView#fill}
     * @return false when it cannot do it for this picture; then the usual way must be taken, and what is in the strip does not count
     * @throws RuntimeException when it went wrong; then call {@link #failed} and take the usual way
     */
    public boolean fill(RawFrame frame, byte[] strip) {
        if (off || frame.width() != 2 * FROM_W || frame.height() != 2 * FROM_H) return false;
        RawFrame.Planes planes = frame.planes();
        if (planes == null || planes.step() < 1 || planes.step() > MOST_STEP) return false;
        if (light == null) prepare();
        if (bright[255] == 0 || planes.fullRange() != fullRange) range(planes.fullRange());
        read(planes);
        write(strip);
        if (!checked) check(frame, strip);
        checked = true;
        faults = 0;
        return true;
    }

    private void prepare() {
        from = new int[FROM_H];
        to = new int[FROM_H];
        Arrays.fill(from, FROM_W);
        for (int p : view.at) {
            if (p < 0) continue;
            int x = p % FROM_W;
            for (int y = p / FROM_W, k = 0; k < 2; k++, y++) {
                from[y] = Math.min(from[y], x);
                to[y] = Math.max(to[y], x + 2);
            }
        }
        light = new byte[FROM_W * FROM_H];
        blue = new byte[FROM_W * FROM_H];
        red = new byte[FROM_W * FROM_H];
        a = new byte[2 * FROM_W];
        b = new byte[2 * FROM_W];
        u = new byte[MOST_STEP * FROM_W];
        v = new byte[MOST_STEP * FROM_W];
    }

    /** BT.601, as PartReader does it. */
    private void range(boolean full) {
        fullRange = full;
        double y = full ? 1 : 255 / 219.0;
        double c = (full ? 1 : 255 / 224.0) * (1 << SHIFT);
        for (int i = 0; i < 256; i++) bright[i] = (int) Math.round((full ? i : i - 16) * y * (1 << SHIFT)) + (1 << SHIFT - 1);
        redV = (int) Math.round(1.402 * c);
        greenU = (int) Math.round(0.344136 * c);
        greenV = (int) Math.round(0.714136 * c);
        blueU = (int) Math.round(1.772 * c);
    }

    private void read(RawFrame.Planes in) {
        // Known to the loop itself, which makes it a good deal faster.
        byte[] a = this.a, b = this.b, u = this.u, v = this.v, light = this.light, blue = this.blue, red = this.red;
        boolean mirrored = in.mirrored();
        int step = in.step();
        int way = mirrored ? -1 : 1;
        for (int y = 0; y < FROM_H; y++) {
            int count = to[y] - from[y];
            if (count <= 0) continue;
            // The rows of the decoder are not mirrored, so this part lies at the other end there.
            int first = 2 * (mirrored ? FROM_W - to[y] : from[y]);
            in.luma(2 * y, first, 2 * count, a);
            in.luma(2 * y + 1, first, 2 * count, b);
            in.chroma(2 * y, first, count, u, v);
            int o = y * FROM_W + (mirrored ? to[y] - 1 : from[y]);
            for (int x = 0, c = 0; x < 2 * count; x += 2, c += step, o += way) {
                light[o] = (byte) ((a[x] & 0xFF) + (a[x + 1] & 0xFF) + (b[x] & 0xFF) + (b[x + 1] & 0xFF) + 2 >> 2);
                blue[o] = u[c];
                red[o] = v[c];
            }
        }
    }

    private void write(byte[] strip) {
        byte[] light = this.light, blue = this.blue, red = this.red, weight = view.weight;
        int[] at = view.at, bright = this.bright;
        int redV = this.redV, greenU = this.greenU, greenV = this.greenV, blueU = this.blueU;
        for (int i = 0, o = 0; i < W * H; i++, o += 3) {
            int p = at[i];
            if (p < 0) {
                strip[o] = strip[o + 1] = strip[o + 2] = 0;
                continue;
            }
            int right = weight[i] >> 4 & 15;
            int low = weight[i] & 15;
            int d = right * low;
            int c = 16 * low - d;
            int b = 16 * right - d;
            int l = bright[(light[p] & 0xFF) * (256 - b - c - d) + (light[p + 1] & 0xFF) * b
                    + (light[p + FROM_W] & 0xFF) * c + (light[p + FROM_W + 1] & 0xFF) * d >> 8];
            // The colour of the nearest point is enough.
            int near = p + (right >> 3) + (low >> 3) * FROM_W;
            int cb = (blue[near] & 0xFF) - 128;
            int cr = (red[near] & 0xFF) - 128;
            strip[o] = limit(l + redV * cr);
            strip[o + 1] = limit(l - greenU * cb - greenV * cr);
            strip[o + 2] = limit(l + blueU * cb);
        }
    }

    private static byte limit(int fixed) {
        int x = fixed >> SHIFT;
        return (byte) (x < 0 ? 0 : Math.min(x, 255));
    }

    private void check(RawFrame frame, byte[] strip) {
        byte[] picture = new byte[FROM_W * FROM_H * 3];
        byte[] usual = new byte[W * H * 3];
        frame.rgb(picture, FROM_W, FROM_H);
        view.fill(picture, usual);
        int[] squares = new int[W / SQUARE * (H / SQUARE) * 3];
        for (int i = 0; i < usual.length; i++) {
            int point = i / 3;
            int square = point / W / SQUARE * (W / SQUARE) + point % W / SQUARE;
            squares[square * 3 + i % 3] += (usual[i] & 0xFF) - (strip[i] & 0xFF);
        }
        long sum = 0;
        for (int s : squares) sum += Math.abs(s);
        if (sum <= (long) MOST_DIFFERENT * usual.length) return;
        close();
        throw new IllegalStateException("another strip: " + sum / usual.length);
    }
}
