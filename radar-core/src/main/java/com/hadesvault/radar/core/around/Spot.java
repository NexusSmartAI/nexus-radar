/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Kind;

/** One box of one look, as a place on the ground. Reused. */
final class Spot {
    /** Before the first look. */
    static final long NEVER = Long.MIN_VALUE;
    /** When the picture was taken. */
    long ms = NEVER;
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
    /** For each of the {@link Sizes#FORMS} how badly it fits, NaN when it cannot be, and the place that it would have. */
    final double[] cost = new double[Sizes.FORMS];
    final double[][] at = new double[Sizes.FORMS][5];
    /** The one that fits best, and the one that the place is of. */
    int best, form;
    /** See {@link Detection#notCar}. */
    boolean notCar, notBig;
    /** Found from its lower edge and its sides, which fit to each other. Else only the direction is of use. */
    boolean fits;
    /** Directions of its sides and the angle of its lower edge below the horizon, as seen from the camera, in degrees. */
    double left, right, low;
    /** That side is cut off by the edge of the picture. */
    boolean cutLeft, cutRight;
    /** The box itself, as shares of the strip. */
    double boxLeft, boxTop, boxRight, boxBottom;
    /** See {@link Tall}. */
    boolean tall;
    /** The fewest metres from the camera to it, NaN when its place says it. See {@link Tall#nearest}. */
    double nearest = Double.NaN;
    /** Middle of the box in the picture that the mover of the boxes sees, and of its lower edge there. */
    double middleX, middleY, footX, footY;
    /** Sides of the box there. */
    double boxWide, boxHigh;

    /** Takes the place that belongs to this form. */
    void use(int i) {
        double[] a = at[i];
        form = i;
        x = a[0];
        y = a[1];
        xx = a[2];
        xy = a[3];
        yy = a[4];
    }

    boolean can(int i) {
        // NaN is never less.
        return fits && cost[i] <= Double.MAX_VALUE;
    }

    float wide() {
        return Sizes.wide(kind, form);
    }

    float along() {
        return Sizes.along(kind, form);
    }

    void copy(Spot o) {
        ms = o.ms;
        boxLeft = o.boxLeft;
        boxTop = o.boxTop;
        boxRight = o.boxRight;
        boxBottom = o.boxBottom;
        tall = o.tall;
        kind = o.kind;
        left = o.left;
        right = o.right;
        low = o.low;
        nearest = o.nearest;
        cutLeft = o.cutLeft;
        cutRight = o.cutRight;
        middleX = o.middleX;
        middleY = o.middleY;
        footX = o.footX;
        footY = o.footY;
        boxWide = o.boxWide;
        boxHigh = o.boxHigh;
        best = o.best;
        form = o.form;
        notCar = o.notCar;
        notBig = o.notBig;
    }
}
