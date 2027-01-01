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
    /**
     * Metres: what goes on over the upper edge and would be so high at the place of its lower edge is a bus or a lorry. Its side can
     * end so high above the road.
     */
    private static final double HANGS = 2.1, SKIRT = 0.6;
    /** Of both side strips: height of the lens, and the angles below the horizon of their upper and lower edge. */
    private static final double SIDE_LENS = 1.1, SIDE_FROM = -22, SIDE_TO = 36;
    /** The strips are so many degrees wide. */
    private static final double ACROSS = 176;

    private Tall() {
    }

    static boolean bus(Place place, Detection d, Kind k) {
        if (k.group != Kind.Group.VEHICLE || k == Kind.THREE_WHEELER || k == Kind.VEHICLE_OR_CYCLE) return false;
        switch (place) {
            case FRONT: return bus(d, 0.68, -22, 34);
            case REAR: return bus(d, 1.2, -16, 42);
            case LEFT: case RIGHT: return bus(d, SIDE_LENS, SIDE_FROM, SIDE_TO) || goesOver(d) && wide(d, SIDE_LENS, SIDE_FROM, SIDE_TO) >= WIDE;
            default: return false;
        }
    }

    /** @param lens height of it above the road. @param from angles below the horizon of the upper and the lower edge of the strip */
    private static boolean bus(Detection d, double lens, double from, double to) {
        double low = from + d.bottom * (to - from);
        if (low < FROM || d.top * (to - from) <= CUT) return false;
        return high(d, lens, from, to) >= HIGH && wide(d, lens, from, to) >= WIDE;
    }

    /** It is cut off by the upper edge of a side view, and what is seen of it is already higher than a car. */
    private static boolean goesOver(Detection d) {
        return SIDE_FROM + d.bottom * (SIDE_TO - SIDE_FROM) >= FROM && d.top * (SIDE_TO - SIDE_FROM) <= CUT
                && high(d, SIDE_LENS, SIDE_FROM, SIDE_TO) >= HANGS;
    }

    private static double wide(Detection d, double lens, double from, double to) {
        return lens * (d.right - d.left) * Math.toRadians(ACROSS) / Math.tan(Math.toRadians(from + d.bottom * (to - from)));
    }

    /** Above the road, when its lower edge stands on the road. */
    private static double high(Detection d, double lens, double from, double to) {
        double top = Math.tan(Math.toRadians(from + d.top * (to - from)));
        return lens * (1 - top / Math.tan(Math.toRadians(from + d.bottom * (to - from))));
    }

    /**
     * Before, behind and between its wheels the lower edge of a bus hangs in the air. Beside the car it is then nearer than that
     * edge says.
     *
     * @param low    angle of its lower edge below the horizon, in degrees
     * @param height of the lens above the road
     * @return the fewest metres that can be from the lens to it; NaN when its lower edge can be believed
     */
    static double nearest(Place place, Detection d, Kind k, double low, double height) {
        if (place != Place.LEFT && place != Place.RIGHT || k.group != Kind.Group.VEHICLE || k == Kind.THREE_WHEELER
                || k == Kind.VEHICLE_OR_CYCLE) return Double.NaN;
        return low < FROM || !goesOver(d) ? Double.NaN : (height - SKIRT) / Math.tan(Math.toRadians(low));
    }
}
