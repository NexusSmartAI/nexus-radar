/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.road;

/**
 * The road in front as if seen from straight above. All lengths are in heights of the camera above the road, because only
 * their relation is known from a picture. In this picture the lines of a lane are upright and parallel.
 *
 * <p>The lens is the one of the first car, as in WideView: the distance from the middle grows evenly with the angle.
 */
final class GroundView {
    /** Size of the picture it reads: a full view of the recorder. Smaller, and a line is too thin. */
    static final int FROM_W = 960, FROM_H = 540;
    /** Only these rows of it are ever needed, however far the camera looks down. */
    static final int TOP = 170, BOTTOM = 336;
    static final int COLUMNS = 281, ROWS = 42;
    /** Between two columns, and from the middle to the edge. */
    static final float STEP = 0.05f, SIDE = 7;
    /** The nearest row and the way to the next one. */
    static final float NEAR = 1.7f, ROW = 0.18f;
    /** Points of the read picture for one radian. */
    private static final double SCALE = 430 / (Math.PI / 2);
    /** The start for this camera: it looks down so many degrees. */
    static final float DOWN = 22;
    /** A smaller change is not worth new tables. */
    private static final float WORTH = 0.1f;

    /** ROWS * COLUMNS, the nearest row first. */
    final byte[] ground = new byte[ROWS * COLUMNS];
    private final int[] at = new int[ROWS * COLUMNS];
    private final byte[] weight = new byte[ROWS * COLUMNS];
    private float down = Float.NaN;
    private double sin, cos;
    float x, y;

    GroundView() {
        down(DOWN);
    }

    void down(float degrees) {
        if (Math.abs(degrees - down) < WORTH) return;
        down = degrees;
        sin = Math.sin(Math.toRadians(degrees));
        cos = Math.cos(Math.toRadians(degrees));
        for (int row = 0, i = 0; row < ROWS; row++) {
            for (int column = 0; column < COLUMNS; column++, i++) {
                project(column * STEP - SIDE, NEAR + row * ROW);
                float px = Math.max(0, Math.min(FROM_W - 1.01f, x * FROM_W - 0.5f));
                float py = Math.max(0, Math.min(BOTTOM - TOP - 1.01f, y * FROM_H - 0.5f - TOP));
                at[i] = (int) py * FROM_W + (int) px;
                weight[i] = (byte) ((int) ((px - (int) px) * 16) << 4 | (int) ((py - (int) py) * 16));
            }
        }
    }

    float down() {
        return down;
    }

    /** Where a point of the road is in the picture, as shares of it; the result is in x and y. */
    void project(float side, float ahead) {
        double cy = cos - sin * ahead;
        double cz = sin + cos * ahead;
        double flat = Math.sqrt(side * side + cy * cy);
        double away = flat < 1e-9 ? 0 : Math.atan2(flat, cz) * SCALE / flat;
        x = (float) (0.5 + side * away / FROM_W);
        y = (float) (0.5 + cy * away / FROM_H);
    }

    /** @param grey brightness of the rows from TOP to BOTTOM */
    void fill(byte[] grey) {
        for (int i = 0; i < at.length; i++) {
            int a = at[i];
            int right = weight[i] >> 4 & 15;
            int low = weight[i] & 15;
            int d = right * low;
            ground[i] = (byte) ((grey[a] & 0xFF) * (256 - 16 * right - 16 * low + d) + (grey[a + 1] & 0xFF) * (16 * right - d)
                    + (grey[a + FROM_W] & 0xFF) * (16 * low - d) + (grey[a + FROM_W + 1] & 0xFF) * d >> 8);
        }
    }
}
