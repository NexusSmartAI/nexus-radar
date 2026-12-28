/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

/** How the sensor picture has to be turned for the screen. All angles are clockwise degrees. */
public final class Geometry {
    private Geometry() {
    }

    /**
     * Turn from the sensor picture to the picture on the screen, before mirroring.
     *
     * @param sensor  SENSOR_ORIENTATION of the camera
     * @param display rotation of the display: 0, 90, 180, 270
     * @param extra   turn chosen by the user
     */
    public static int sensorTurn(int sensor, int display, int extra, boolean front) {
        // A front camera is shown as in a mirror, and mirroring reverses the sense of the other turns.
        return norm(front ? sensor + display - extra : sensor - display + extra);
    }

    public static boolean mirrored(boolean front, boolean user) {
        return front != user;
    }

    public static int norm(int degrees) {
        return ((degrees % 360) + 360) % 360;
    }

    /** Biggest size with the shape w:h inside maxW x maxH, packed as width in the high and height in the low half. */
    public static long fit(int w, int h, int maxW, int maxH) {
        if (w <= 0 || h <= 0 || maxW <= 0 || maxH <= 0) return 0;
        long fw = maxW;
        long fh = (long) maxW * h / w;
        if (fh > maxH) {
            fh = maxH;
            fw = (long) maxH * w / h;
        }
        return Math.max(1, fw) << 32 | Math.max(1, fh);
    }
}
