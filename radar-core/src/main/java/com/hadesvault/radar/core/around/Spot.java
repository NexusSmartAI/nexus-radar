/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Kind;

/** One box of one look, as a place on the ground. Reused. */
final class Spot {
    /** The box; it belongs to the caller and is only valid during one look. */
    Detection from;
    /** Another box of the same look around the same thing, or null. */
    Detection also;
    Kind kind;
    float score;
    /** Middle of the thing, in metres from the middle of the car: to the right, and ahead. */
    double x, y;
    /** How sure that is: the covariance in square metres. */
    double xx, xy, yy;
    /** It stands across the own way. */
    boolean across;
    /** Found from its lower edge and its sides, which fit to each other. Else only the direction is of use. */
    boolean fits;
    /** Directions of its sides and the angle of its lower edge below the horizon, as seen from the camera, in degrees. */
    double left, right, low;
    /** That side is cut off by the edge of the picture. */
    boolean cutLeft, cutRight;
    /** Middle of the box in the picture that the mover of the boxes sees, and of its lower edge there. */
    double middleX, middleY, footX, footY;

    void copy(Spot o) {
        kind = o.kind;
        left = o.left;
        right = o.right;
        low = o.low;
        cutLeft = o.cutLeft;
        cutRight = o.cutRight;
        middleX = o.middleX;
        middleY = o.middleY;
        footX = o.footX;
        footY = o.footY;
    }
}
