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

    public CameraNumbers(double height, double down, double roll, double turn, double k1, double k3, double k5,
                         double middleX, double middleY, double x, double y) {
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
