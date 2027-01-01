/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

/**
 * How one camera is built in, for places in metres. Not the numbers of {@link com.hadesvault.radar.core.detect.WideView}: those
 * shape the picture for the network and stay as they are. Lengths in metres, angles in degrees, points of a view of 960x540.
 */
public final class CameraNumbers {
    static final double W = 960, H = 540;
    /** Above the road. */
    final double height;
    /** So far it looks below the horizon, is turned around its own axis, and looks to the right of straight ahead. */
    final double down, roll, turn;
    /** Distance from the middle of the picture for an angle a: a * k1 + a^3 * k3 + a^5 * k5. */
    final double k1, k3, k5;
    /** The middle of the lens in the picture. */
    final double middleX, middleY;
    /** Its place in the car: to the right of the middle, and ahead of it. */
    final double x, y;

    /** Without a table: this far to each side of its turn it sees the road, and as steep as it likes. */
    private static final double USUAL = 45, STEEP = 90;
    /** See {@link #sees(double)}: from 90 degrees to the left of its turn to 90 to the right, or null. */
    private final double[] lowest;

    public CameraNumbers(double height, double down, double roll, double turn, double k1, double k3, double k5,
                         double middleX, double middleY, double x, double y) {
        this(height, down, roll, turn, k1, k3, k5, middleX, middleY, x, y, null);
    }

    private CameraNumbers(double height, double down, double roll, double turn, double k1, double k3, double k5,
                          double middleX, double middleY, double x, double y, double[] lowest) {
        this.lowest = lowest;
        this.height = height;
        this.down = down;
        this.roll = roll;
        this.turn = turn;
        this.k1 = k1;
        this.k3 = k3;
        this.k5 = k5;
        this.middleX = middleX;
        this.middleY = middleY;
        this.x = x;
        this.y = y;
    }

    /**
     * The same camera with what the body of the car and the edge of its picture leave free.
     *
     * @param degrees how far below the horizon it sees, in even steps of its turn from 90 degrees left to 90 right; less than 0
     *                where it sees no road at all
     */
    CameraNumbers seeing(double... degrees) {
        return new CameraNumbers(height, down, roll, turn, k1, k3, k5, middleX, middleY, x, y, degrees);
    }

    /** So far below the horizon it still sees the road in that direction, in degrees right of its turn; less than 0 when not at all. */
    double sees(double aside) {
        if (lowest == null) return Math.abs(aside) <= USUAL ? STEEP : -1;
        double at = (aside + 90) / 180 * (lowest.length - 1);
        int i = (int) Math.floor(at);
        if (i < 0 || at > lowest.length - 1) return -1;
        if (at == i) return lowest[i];
        // Between something and nothing there is nothing.
        if (lowest[i] < 0 || lowest[i + 1] < 0) return -1;
        return lowest[i] + (at - i) * (lowest[i + 1] - lowest[i]);
    }

    /**
     * How much of a thing stands on road that this camera sees, 0 to 1: its near side, in directions from left to right.
     *
     * @param px its middle, as {@link #x} and {@link #y}
     * @param wide its half sides
     */
    double sees(double px, double py, double wide, double along) {
        double c = Math.cos(Math.toRadians(turn));
        double s = Math.sin(Math.toRadians(turn));
        double left = 180, right = -180;
        for (int k = 0; k < 4; k++) {
            double dx = px + (k < 2 ? -wide : wide) - x;
            double dy = py + (k % 2 == 0 ? -along : along) - y;
            double a = Math.toDegrees(Math.atan2(dx * c - dy * s, dx * s + dy * c));
            left = Math.min(left, a);
            right = Math.max(right, a);
        }
        // It is behind the camera, or around it.
        if (right - left > 180) return 0;
        int seen = 0;
        for (int i = 0; i < PARTS; i++) {
            double a = left + (right - left) * (i + 0.5) / PARTS;
            double foot = foot(px, py, wide, along, Math.toRadians(a + turn));
            if (foot > 0 && Math.toDegrees(Math.atan2(height, foot)) <= sees(a)) seen++;
        }
        return seen / (double) PARTS;
    }

    private static final int PARTS = 8;

    /** So far away the near side of that rectangle is in this direction, in radians to the right of ahead. 0 when it is not there. */
    private double foot(double px, double py, double wide, double along, double way) {
        double from = 0, to = Double.MAX_VALUE;
        for (int k = 0; k < 2; k++) {
            double go = k == 0 ? Math.sin(way) : Math.cos(way);
            double off = k == 0 ? px - x : py - y;
            double half = k == 0 ? wide : along;
            if (Math.abs(go) < 1e-9) {
                if (Math.abs(off) > half) return 0;
                continue;
            }
            double a = (off - half) / go;
            double b = (off + half) / go;
            from = Math.max(from, Math.min(a, b));
            to = Math.min(to, Math.max(a, b));
        }
        return from < to ? from : 0;
    }

    /**
     * Where a point of the picture is seen from the camera.
     *
     * @param px  shares of the picture, left and right as in the world
     * @param out gets degrees to the right of its turn, and degrees below the horizon
     */
    void look(double px, double py, double[] out) {
        double u = px * W - middleX;
        double v = py * H - middleY;
        double away = Math.sqrt(u * u + v * v);
        double a = away / k1;
        for (int i = 0; i < 8; i++) {
            double q = a * a;
            a -= (a * (k1 + q * (k3 + q * k5)) - away) / (k1 + q * (3 * k3 + q * 5 * k5));
        }
        double s = away < 1e-9 ? 0 : Math.sin(a) / away;
        double r = Math.toRadians(roll);
        double d = Math.toRadians(down);
        double cx = Math.cos(r) * u * s + Math.sin(r) * v * s;
        double cy = -Math.sin(r) * u * s + Math.cos(r) * v * s;
        double cz = Math.cos(a);
        double low = Math.cos(d) * cy + Math.sin(d) * cz;
        double ahead = -Math.sin(d) * cy + Math.cos(d) * cz;
        out[0] = Math.toDegrees(Math.atan2(cx, ahead));
        out[1] = Math.toDegrees(Math.atan2(low, Math.sqrt(cx * cx + ahead * ahead)));
    }
}
