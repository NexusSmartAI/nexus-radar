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

    /**
     * The forms that a vehicle can have when its name says little: the usual one of that name, a three-wheeler, a lorry or small
     * bus, and a bus.
     */
    static final int FORMS = 4;
    /** The last one of them. */
    static final int BUS = 3;
    private static final float[] FORM_WIDE = {0, 1.3f, 2.2f, 2.5f}, FORM_LONG = {0, 2.7f, 7, 11};
    /** So much better, in squared usual errors, a form must fit than another one: how rare it is. And when it is too high for a car. */
    private static final double[] RARE = {0, 2, 3, 4}, RARE_HIGH = {2, 3, 1, 1.5};

    private Sizes() {
    }

    private static void set(Kind k, float wide, float along) {
        WIDE[k.ordinal()] = wide;
        LONG[k.ordinal()] = along;
    }

    /** Its name does not say which form it has. */
    static boolean unsure(Kind k) {
        return k == Kind.VEHICLE || k == Kind.VAN || k == Kind.TRUCK || k == Kind.BUS;
    }

    /** @return how rare this form is among such things, NaN when it cannot be */
    static double rare(Kind k, int form, boolean notCar, boolean notBig) {
        if (form == 0) return notCar && k == Kind.VEHICLE ? RARE_HIGH[0] : 0;
        if (!unsure(k) || (form == 1 ? notCar || k == Kind.TRUCK || k == Kind.BUS : notBig)) return Double.NaN;
        return notCar ? RARE_HIGH[form] : RARE[form];
    }

    static float wide(Kind k, int form) {
        return form == 0 ? wide(k) : FORM_WIDE[form];
    }

    static float along(Kind k, int form) {
        return form == 0 ? along(k) : FORM_LONG[form];
    }

    static float wide(Kind k) {
        return WIDE[k.ordinal()];
    }

    static float along(Kind k) {
        return LONG[k.ordinal()];
    }
}
