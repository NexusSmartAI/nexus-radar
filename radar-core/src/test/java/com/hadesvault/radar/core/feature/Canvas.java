/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import java.util.Random;

/** Test help: makes grey pictures with ground, things, noise, rain and light. Always the same for the same seed. */
final class Canvas {
    static final int W = Sight.GREY_W;
    static final int H = Sight.GREY_H;
    final float[] v = new float[W * H];
    private final Random random;

    Canvas(long seed) {
        random = new Random(seed);
    }

    /** A yard: rough ground, a wall with windows and some posts. Moved by whole points for a shaking camera. */
    static Canvas yard(long seed, int dx, int dy) {
        Canvas c = new Canvas(seed);
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) c.v[y * W + x] = yardAt(x - dx, y - dy);
        }
        return c;
    }

    private static float yardAt(int x, int y) {
        if (y < 60) {
            boolean window = Math.floorMod(x, 50) > 15 && Math.floorMod(x, 50) < 38 && y > 15 && y < 45;
            return window ? 60 : 140 + 10 * (float) Math.sin(x * 0.05);
        }
        if (x > 40 && x < 52 && y < 110 || x > 260 && x < 270 && y < 120) return 190;
        return 95 + 12 * (float) Math.sin(x * 0.09 + y * 0.05) + 8 * (float) Math.sin(y * 0.21) + (y - 60) * 0.15f;
    }

    Canvas flat(float value) {
        java.util.Arrays.fill(v, value);
        return this;
    }

    Canvas light(float gain, float offset) {
        for (int i = 0; i < v.length; i++) v[i] = v[i] * gain + offset;
        return this;
    }

    Canvas noise(float sigma) {
        for (int i = 0; i < v.length; i++) v[i] += sigma * (float) random.nextGaussian();
        return this;
    }

    Canvas rain(int streaks) {
        for (int i = 0; i < streaks; i++) {
            int x = random.nextInt(W - 2);
            int y = random.nextInt(H - 24);
            for (int j = 0; j < 12 + random.nextInt(12); j++) {
                v[(y + j) * W + x] += 60;
                v[(y + j) * W + x + 1] += 30;
            }
        }
        return this;
    }

    Canvas box(int left, int top, int right, int bottom, float value) {
        for (int y = Math.max(0, top); y < Math.min(H, bottom); y++) {
            for (int x = Math.max(0, left); x < Math.min(W, right); x++) v[y * W + x] = value;
        }
        return this;
    }

    /** Head, light shirt and dark trousers. */
    Canvas person(int x, int bottom, int height) {
        int w = height / 4;
        box(x - w / 3, bottom - height, x + w / 3, bottom - height * 5 / 6, 170);
        box(x - w / 2, bottom - height * 5 / 6, x + w / 2, bottom - height * 2 / 5, 215);
        return box(x - w / 2, bottom - height * 2 / 5, x + w / 2, bottom, 25);
    }

    /** A spot of light with soft borders. */
    Canvas spot(float x, float y, float radius, float more) {
        for (int j = 0; j < H; j++) {
            for (int i = 0; i < W; i++) {
                double d = ((i - x) * (i - x) + (j - y) * (j - y)) / (radius * radius);
                v[j * W + i] += more * (float) Math.exp(-d);
            }
        }
        return this;
    }

    /** Lane line x = middle + slope * (row - horizon); gap in rows makes it broken. */
    Canvas line(int horizon, float middle, float slope, float value, boolean broken) {
        for (int y = horizon + 4; y < H; y++) {
            int d = y - horizon;
            // Broken lines get shorter towards the horizon.
            if (broken && Math.floorMod((int) (600f / d), 12) >= 6) continue;
            float x = middle + slope * d;
            float half = 0.06f * d + 0.5f;
            for (int i = Math.max(0, Math.round(x - half)); i <= Math.min(W - 1, Math.round(x + half)); i++) v[y * W + i] = value;
        }
        return this;
    }

    byte[] bytes() {
        byte[] out = new byte[v.length];
        for (int i = 0; i < v.length; i++) out[i] = (byte) Math.max(0, Math.min(255, Math.round(v[i])));
        return out;
    }
}
