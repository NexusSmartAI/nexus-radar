/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.layout;

import java.util.Random;

/** A made-up video of a recorder: streets with things on them that go by, seen by several cameras in one picture. */
final class DrawnVideo implements Luma {
    /** How the things go through a view. */
    enum Way { STILL, OUT, IN, LEFT, RIGHT }

    static final class Cell {
        final ViewPart part;
        final Way way;
        final long seed;
        /** The lens leaves dark corners. */
        boolean round;
        /** A whole circle: in a tall view much is black above and below it. */
        boolean circle;
        boolean black;

        Cell(ViewPart part, Way way, long seed) {
            this.part = part;
            this.way = way;
            this.seed = seed;
        }

        Cell round() {
            round = true;
            return this;
        }

        Cell circle() {
            circle = true;
            return this;
        }

        Cell black() {
            black = true;
            return this;
        }
    }

    private static final int TILE = 64;

    private final int width;
    private final int height;
    private final Cell[] cells;
    private final byte[] points;
    /** Of a night without lamps. */
    boolean dark;

    DrawnVideo(int width, int height, Cell... cells) {
        this.width = width;
        this.height = height;
        this.cells = cells;
        points = new byte[width * height];
    }

    static Cell cell(int left, int top, int right, int bottom, Way way, long seed) {
        return new Cell(new ViewPart(left, top, right, bottom), way, seed);
    }

    /** @param scene another place on the road @param moved so many points since the first picture of the pair */
    DrawnVideo draw(int scene, int moved) {
        for (Cell c : cells) draw(c, scene, moved);
        return this;
    }

    private void draw(Cell c, int scene, int moved) {
        int left = c.part.left * width / 12;
        int top = c.part.top * height / 12;
        int w = c.part.right * width / 12 - left;
        int h = c.part.bottom * height / 12 - top;
        Random random = new Random(c.seed * 1000 + (c.way == Way.STILL ? 0 : scene));
        byte[] light = new byte[TILE * TILE];
        for (int i = 0; i < light.length; i++) light[i] = (byte) (60 + random.nextInt(140));
        Random noise = new Random(scene * 31L + moved);
        float size = Math.max(12, w / 25f);
        float grow = 1 + (c.way == Way.OUT ? 1 : c.way == Way.IN ? -1 : 0) * moved / (w * 0.25f);
        float aside = c.way == Way.LEFT ? moved : c.way == Way.RIGHT ? -moved : 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float dx = x - w / 2f;
                float dy = y - h / 2f;
                int v = 16;
                boolean outside = c.round && Math.hypot(dx / w, dy / h) > 0.58f || c.circle && Math.hypot(dx, dy) > w * 0.47f;
                if (!c.black && !outside) {
                    // Turned a little: a street has no edges that run upright through the whole view.
                    float px = (dx / grow + aside) / size;
                    float py = dy / grow / size;
                    float a = px * 0.85f - py * 0.53f + 1000;
                    float b = px * 0.53f + py * 0.85f + 1000;
                    int i = (int) a;
                    int k = (int) b;
                    float s = smooth(a - i);
                    float t = smooth(b - k);
                    v = Math.round((at(light, i, k) * (1 - s) + at(light, i + 1, k) * s) * (1 - t)
                            + (at(light, i, k + 1) * (1 - s) + at(light, i + 1, k + 1) * s) * t) + noise.nextInt(3) - 1;
                }
                points[(top + y) * width + left + x] = (byte) (dark ? 16 + (v - 16) / 8 : v);
            }
        }
    }

    /** Soft edges, as a lens and a small video show them. */
    private static float smooth(float v) {
        return v * v * (3 - 2 * v);
    }

    private static int at(byte[] light, int x, int y) {
        return light[y % TILE * TILE + x % TILE] & 0xFF;
    }

    @Override
    public int width() {
        return width;
    }

    @Override
    public int height() {
        return height;
    }

    @Override
    public void row(int y, byte[] out) {
        System.arraycopy(points, y * width, out, 0, width);
    }
}
