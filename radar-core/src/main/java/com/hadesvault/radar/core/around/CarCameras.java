/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import com.hadesvault.radar.core.source.Place;

/** The four cameras of one car. Another car needs another one of these; without it there are no places in metres. */
public final class CarCameras {
    /** Half sides of the own car. */
    final double halfWide, halfLong;
    /** The car turns around this point, behind its middle: the rear axle. */
    final double axle;
    private final CameraNumbers front, rear, left, right;

    /** Any camera can be null. */
    public CarCameras(CameraNumbers front, CameraNumbers rear, CameraNumbers left, CameraNumbers right,
                      double halfWide, double halfLong, double axle) {
        this.front = front;
        this.rear = rear;
        this.left = left;
        this.right = right;
        this.halfWide = halfWide;
        this.halfLong = halfLong;
        this.axle = axle;
    }

    /**
     * What the strips of the detector show of the road, without the own body, each 6 degrees: counted on the masks of the
     * recordings. Nobody has to measure them anew for a small change; they only choose the next look.
     */
    private static final double[] FRONT = {-1, -1, 33.5, 33.5, 33.5, 33.5, 33.5, 33.5, 33.5, 33.5, 33.5, 33.5, 33.5, 33.5, 33.5, 33.5,
            33.5, 33.5, 33.5, 33.5, 33.5, 33.5, 33.5, 33.5, 33.5, 33.5, 33.5, 33.5, 33.5, -1, -1};
    private static final double[] REAR = {26.5, 39.5, 40, 40.5, 41, 41.5, 42, 42.5, 43, 43.5, 43.5, 44, 44, 44.5, 44.5, 44.5,
            45, 45, 45, 45, 45, 44.5, 44.5, 44.5, 44, 44, 43.5, 43, 42.5, 32, -1};
    private static final double[] LEFT = {37, 38, 39, 40, 41, 41.5, 42, 42.5, 43, 43.5, 43.5, 44, 44, 44, 44, 43.5,
            43.5, 43, 43, 42.5, 42, 41.5, 40.5, 40, 39, 38, 37, 36, 34.5, 16, 8};
    private static final double[] RIGHT = {9, 19.5, 30, 30.5, 31.5, 32, 32.5, 33, 33.5, 34, 34.5, 35, 35, 35.5, 35.5, 36,
            36.5, 36.5, 36.5, 37, 37, 37, 37, 37, 37, 37, 37, 36.5, 36.5, 36, 8.5};

    /**
     * The first car. Found from the way in which the road moves through the pictures of one drive, not with a tape measure.
     * The height of the front camera is the least sure number: three ways to find it gave 0.44 to 0.68 m.
     */
    public static CarCameras first() {
        return new CarCameras(
                new CameraNumbers(0.68, 24, 0, 0, 273.746, 0, 0, 480, 270, 0, 1.85).seeing(FRONT),
                new CameraNumbers(1.2544, 49.6587, -2.6659, 181.557, 265.0464, -6.6228, 0.7396, 476.316, 262.253, 0, -1.85).seeing(REAR),
                new CameraNumbers(1.2216, 48.9583, -0.1399, -78.6395, 278.9503, -14.9699, -0.3746, 465.098, 265.273, -0.9, 0.5).seeing(LEFT),
                new CameraNumbers(1.1632, 45.9734, 0.3676, 78.2926, 271.4458, -8.6938, -1.9122, 500.445, 287.113, 0.9, 0.5).seeing(RIGHT),
                0.85, 2.1, -1.25);
    }

    /** @return null when nothing is known about that camera */
    CameraNumbers of(Place p) {
        switch (p) {
            case FRONT: return front;
            case REAR: return rear;
            case LEFT: return left;
            case RIGHT: return right;
            default: return null;
        }
    }
}
