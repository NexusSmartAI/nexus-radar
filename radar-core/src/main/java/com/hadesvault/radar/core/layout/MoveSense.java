/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.layout;

import java.util.Arrays;

/**
 * How the street moves through each view while the car drives forward. Before the car it grows out of the middle, behind the
 * car it shrinks into it, and beside the car it passes to one side. Taken from two pictures shortly after each other, many
 * times. It cannot tell a left camera from a mirrored right one, so it is only good for a proposal. One thread.
 */
public final class MoveSense {
    /** Both pictures are made so small first. */
    static final int W = 480, H = 270;
    private static final int BLOCK = 12;
    /** Grey values between a point and its neighbour, on the average, so that a block can be found again. */
    private static final int TEXTURE = 5;
    /** Average difference of a point at its new place. */
    private static final int FOUND = 12;
    /** Anywhere else it must fit so much worse. */
    private static final float ALONE = 1.25f;
    private static final int LEAST_BLOCKS = 10;

    private final ViewPart[] views;
    private final byte[] before = new byte[W * H];
    private final byte[] after = new byte[W * H];
    private byte[] row = {};
    private boolean one;
    private final int[] pairs;
    private final int[] right;
    private final int[] out;
    private final float[] aside = new float[W * H / BLOCK / BLOCK];
    private final float[] outward = new float[aside.length];

    public MoveSense(Layout layout) {
        views = layout.views.toArray(new ViewPart[0]);
        pairs = new int[views.length];
        right = new int[views.length];
        out = new int[views.length];
    }

    /** The first picture of a pair. */
    public void first(Luma p) {
        small(p, before);
        one = true;
    }

    /** The second one, about a tenth to a third of a second later. */
    public void second(Luma p) {
        if (!one) return;
        one = false;
        small(p, after);
        for (int i = 0; i < views.length; i++) compare(i);
    }

    private void small(Luma p, byte[] to) {
        int w = p.width();
        if (row.length < w) row = new byte[w];
        for (int y = 0, i = 0; y < H; y++) {
            p.row((2 * y + 1) * p.height() / (2 * H), row);
            for (int x = 0; x < W; x++) to[i++] = row[(2 * x + 1) * w / (2 * W)];
        }
    }

    private void compare(int view) {
        ViewPart v = views[view];
        int left = v.left * W / ViewPart.GRID;
        int top = v.top * H / ViewPart.GRID;
        int right = v.right * W / ViewPart.GRID;
        int bottom = v.bottom * H / ViewPart.GRID;
        int reach = Math.max(6, (right - left) / 12);
        int up = Math.max(4, reach / 2);
        int n = 0;
        for (int y = top + up; y + BLOCK + up <= bottom; y += BLOCK) {
            for (int x = left + reach; x + BLOCK + reach <= right; x += BLOCK) {
                if (!textured(x, y)) continue;
                int best = Integer.MAX_VALUE;
                int bestX = 0;
                int bestY = 0;
                for (int dy = -up; dy <= up; dy++) {
                    for (int dx = -reach; dx <= reach; dx++) {
                        int d = differ(x, y, dx, dy, best);
                        if (d >= best) continue;
                        best = d;
                        bestX = dx;
                        bestY = dy;
                    }
                }
                // What stays is the own car or a sign in the picture.
                if (best > FOUND * BLOCK * BLOCK / 4 || Math.abs(bestX) + Math.abs(bestY) < 2) continue;
                if (!alone(x, y, bestX, bestY, reach, up, best)) continue;
                float cx = x + BLOCK / 2f - (left + right) / 2f;
                float cy = y + BLOCK / 2f - (top + bottom) / 2f;
                aside[n] = bestX;
                outward[n++] = (float) ((cx * bestX + cy * bestY) / Math.max(1, Math.hypot(cx, cy)));
            }
        }
        if (n < LEAST_BLOCKS) return;
        pairs[view]++;
        this.right[view] += sign(middle(aside, n));
        out[view] += sign(middle(outward, n));
    }

    private static int sign(float v) {
        return v > 0.5f ? 1 : v < -0.5f ? -1 : 0;
    }

    private static float middle(float[] v, int n) {
        Arrays.sort(v, 0, n);
        return v[n / 2];
    }

    private boolean textured(int x, int y) {
        int sum = 0;
        for (int r = 0; r < BLOCK; r += 2) {
            int i = (y + r) * W + x;
            for (int c = 0; c < BLOCK; c += 2) sum += Math.abs((before[i + c] & 0xFF) - (before[i + c + 1] & 0xFF));
        }
        return sum >= TEXTURE * BLOCK * BLOCK / 4;
    }

    /** Each second point of each second row. */
    private int differ(int x, int y, int dx, int dy, int enough) {
        int sum = 0;
        for (int r = 0; r < BLOCK && sum < enough; r += 2) {
            int i = (y + r) * W + x;
            int k = i + dy * W + dx;
            for (int c = 0; c < BLOCK; c += 2) sum += Math.abs((before[i + c] & 0xFF) - (after[k + c] & 0xFF));
        }
        return sum;
    }

    /** Along a fence or a line a block fits in many places; such a block says nothing. */
    private boolean alone(int x, int y, int bestX, int bestY, int reach, int up, int best) {
        int limit = (int) (best * ALONE) + BLOCK * BLOCK / 4;
        for (int dy = -up; dy <= up; dy += 2) {
            for (int dx = -reach; dx <= reach; dx += 2) {
                if (Math.abs(dx - bestX) <= 2 && Math.abs(dy - bestY) <= 2) continue;
                if (differ(x, y, dx, dy, limit) < limit) return false;
            }
        }
        return true;
    }

    /** Pairs in which so much moved in this view that they count. */
    public int pairs(int view) {
        return pairs[view];
    }

    /** 1: always out of the middle, -1: always into it, 0: undecided. */
    public float outward(int view) {
        return pairs[view] == 0 ? 0 : (float) out[view] / pairs[view];
    }

    /** 1: always to the right, -1: always to the left. */
    public float toRight(int view) {
        return pairs[view] == 0 ? 0 : (float) right[view] / pairs[view];
    }
}
