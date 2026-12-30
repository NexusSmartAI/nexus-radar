/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import com.hadesvault.radar.core.detect.Kind;

/** Usual sides of the things on a road, in metres. Only used to find the middle of a thing behind the edge that is seen. */
final class Sizes {
    private static final float[] WIDE = new float[Kind.values().length];
    private static final float[] LONG = new float[Kind.values().length];

    static {
        for (Kind k : Kind.values()) set(k, 0.5f, 0.5f);
        set(Kind.CAR, 1.7f, 4.2f);
        set(Kind.VEHICLE, 1.7f, 4.2f);
        set(Kind.VAN, 1.8f, 4.8f);
        set(Kind.THREE_WHEELER, 1.3f, 2.7f);
        set(Kind.VEHICLE_OR_CYCLE, 1.1f, 2.7f);
        set(Kind.BUS, 2.5f, 10);
        set(Kind.TRAIN, 2.5f, 10);
        set(Kind.TRUCK, 2.2f, 6.5f);
        set(Kind.MOTORCYCLE, 0.7f, 2);
        set(Kind.BICYCLE, 0.6f, 1.8f);
        set(Kind.COW, 0.7f, 2.2f);
        set(Kind.HORSE, 0.6f, 2.2f);
        set(Kind.ELEPHANT, 1.8f, 4);
        set(Kind.ANIMAL, 0.6f, 1.5f);
        set(Kind.SHEEP, 0.4f, 1);
        set(Kind.DOG, 0.3f, 0.9f);
    }

    private Sizes() {
    }

    private static void set(Kind k, float wide, float along) {
        WIDE[k.ordinal()] = wide;
        LONG[k.ordinal()] = along;
    }

    static float wide(Kind k) {
        return WIDE[k.ordinal()];
    }

    static float along(Kind k) {
        return LONG[k.ordinal()];
    }
}
