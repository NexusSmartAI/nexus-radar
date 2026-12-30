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
     * The first car. Found from the way in which the road moves through the pictures of one drive, not with a tape measure.
     * The height of the front camera is the least sure number: three ways to find it gave 0.44 to 0.68 m.
     */
    public static CarCameras first() {
        return new CarCameras(
                new CameraNumbers(0.68, 24, 0, 0, 273.746, 0, 0, 480, 270, 0, 1.85),
                new CameraNumbers(1.2544, 49.6587, -2.6659, 181.557, 265.0464, -6.6228, 0.7396, 476.316, 262.253, 0, -1.85),
                new CameraNumbers(1.2216, 48.9583, -0.1399, -78.6395, 278.9503, -14.9699, -0.3746, 465.098, 265.273, -0.9, 0.5),
                new CameraNumbers(1.1632, 45.9734, 0.3676, 78.2926, 271.4458, -8.6938, -1.9122, 500.445, 287.113, 0.9, 0.5),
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
