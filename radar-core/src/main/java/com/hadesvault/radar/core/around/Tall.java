/*
 * Copyright 2027 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.source.Place;

/**
 * Whether a box is as high and as wide as only a bus or a lorry is. The same measure with the same numbers as in
 * {@link com.hadesvault.radar.core.detect.WideView}, with which the limits were found: they make the cars of the recordings as
 * high as cars are. One such look can be an error, two of one thing were never a car.
 */
final class Tall {
    /** Metres. Lower limits also call cars long. */
    static final double HIGH = 2.4, WIDE = 2.5;
    /** Nearer to the horizon, in degrees, nothing can be measured; and a box that ends so near to the upper edge is cut off. */
    private static final double FROM = 6, CUT = 1;
    /** The strips are so many degrees wide. */
    private static final double ACROSS = 176;

    private Tall() {
    }

    static boolean bus(Place place, Detection d, Kind k) {
        if (k.group != Kind.Group.VEHICLE || k == Kind.THREE_WHEELER || k == Kind.VEHICLE_OR_CYCLE) return false;
        switch (place) {
            case FRONT: return bus(d, 0.68, -22, 34);
            case REAR: return bus(d, 1.2, -16, 42);
            case LEFT: case RIGHT: return bus(d, 1.1, -22, 36);
            default: return false;
        }
    }

    /** @param lens height of it above the road. @param from angles below the horizon of the upper and the lower edge of the strip */
    private static boolean bus(Detection d, double lens, double from, double to) {
        double low = from + d.bottom * (to - from);
        if (low < FROM || d.top * (to - from) <= CUT) return false;
        double slope = Math.tan(Math.toRadians(low));
        double high = lens * (1 - Math.tan(Math.toRadians(from + d.top * (to - from))) / slope);
        double wide = lens * (d.right - d.left) * Math.toRadians(ACROSS) / slope;
        return high >= HIGH && wide >= WIDE;
    }
}
