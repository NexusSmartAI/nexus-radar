/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.road;

import com.hadesvault.radar.core.source.RawFrame;

import java.util.Arrays;
import java.util.Random;

/** A drawn road as the wide camera sees it. Lengths in heights of the camera. */
public final class DrawnRoad implements RawFrame {
    public static final int W = 960, H = 540;
    private static final int ROAD = 90;
    final byte[] grey = new byte[W * H];
    private final float[] side = new float[W * H];
    private final float[] ahead = new float[W * H];
    private long taken;

    public DrawnRoad(float down) {
        double sin = Math.sin(Math.toRadians(down)), cos = Math.cos(Math.toRadians(down));
        for (int i = 0; i < grey.length; i++) {
            double x = i % W + 0.5 - W / 2.0, y = i / W + 0.5 - H / 2.0;
            double r = Math.hypot(x, y);
            double angle = r / (430 / (Math.PI / 2));
            double dx = Math.sin(angle) * x / r, dy = Math.sin(angle) * y / r, dz = Math.cos(angle);
            double drop = dy * cos + dz * sin;
            side[i] = drop <= 0.02 ? Float.NaN : (float) (dx / drop);
            ahead[i] = (float) ((dz * cos - dy * sin) / drop);
        }
        clear();
    }

    /** Only road and sky. */
    public DrawnRoad clear() {
        for (int i = 0; i < grey.length; i++) grey[i] = (byte) (Float.isNaN(side[i]) ? 190 : ROAD);
        return this;
    }

    /** @param at place of its middle to the side @param gap 0: a full line; else so much paint and then so much road */
    public DrawnRoad line(float at, float wide, int light, float gap, float begin) {
        for (int i = 0; i < grey.length; i++) {
            if (!(Math.abs(side[i] - at) <= wide / 2)) continue;
            if (gap > 0 && (ahead[i] + begin) % (2 * gap) >= gap) continue;
            grey[i] = (byte) light;
        }
        return this;
    }

    public DrawnRoad line(float at) {
        return line(at, 0.2f, 180, 0, 0);
    }

    /** Everything to the right of this, like a pavement. */
    public DrawnRoad beyond(float at, int light) {
        for (int i = 0; i < grey.length; i++) if (side[i] >= at) grey[i] = (byte) light;
        return this;
    }

    public DrawnRoad noise(int most, long seed) {
        Random r = new Random(seed);
        for (int i = 0; i < grey.length; i++) {
            grey[i] = (byte) Math.max(0, Math.min(255, (grey[i] & 0xFF) + r.nextInt(2 * most + 1) - most));
        }
        return this;
    }

    public DrawnRoad taken(long ms) {
        taken = ms;
        return this;
    }

    @Override
    public int width() {
        return W;
    }

    @Override
    public int height() {
        return H;
    }

    @Override
    public long takenMs() {
        return taken;
    }

    @Override
    public void rgb(byte[] out, int width, int height) {
        Arrays.fill(out, (byte) ROAD);
    }

    @Override
    public void grey(byte[] out, int width, int height) {
        for (int y = 0, i = 0; y < height; y++) {
            for (int x = 0; x < width; x++) out[i++] = grey[y * H / height * W + x * W / width];
        }
    }

    @Override
    public boolean greyRows(byte[] out, int from, int to) {
        System.arraycopy(grey, from * W, out, 0, (to - from) * W);
        return true;
    }

    @Override
    public void argb(int[] out, int width, int height) {
        throw new UnsupportedOperationException();
    }
}
