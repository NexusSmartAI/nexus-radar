/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.core.detect.Kind;

/**
 * What a thing looks like: vehicles are plain grey bodies of four sizes, because the exact kind is often not sure and never matters.
 * Who has no body of metal around him, and what lies on the road, is a sign that stands above its place. No Android classes.
 */
enum Form {
    TWO(0.8f, 2.05f, 1.42f), THREE(1.3f, 2.7f, 1.4f), CAR(1.8f, 4.4f, 1.3f), LONG(2.5f, 11, 1.75f),
    PERSON, ANIMAL, THING,
    /** Something moved, and nobody knows what. */
    MOVED;

    private static final float SMALL = 3.4f, BIG = 5.6f, CYCLE = 2.3f;

    /** The size of its pictures in metres; they are pulled to the true one. A little lower than in life, so that less is hidden. */
    final float wide, along, high;

    Form(float wide, float along, float high) {
        this.wide = wide;
        this.along = along;
        this.high = high;
    }

    Form() {
        this(0.5f, 0.5f, 0);
    }

    /** @param along how long it seems to be, in metres: the only thing that a vehicle without a name tells */
    static Form of(Kind k, float along) {
        switch (k.group) {
            case PERSON: return PERSON;
            case CYCLE: return TWO;
            case ANIMAL: return ANIMAL;
            case VEHICLE: break;
            default: return THING;
        }
        switch (k) {
            case THREE_WHEELER: return THREE;
            case BUS: case TRUCK: case TRAIN: return LONG;
            default: return along < CYCLE ? TWO : along < SMALL ? THREE : along < BIG ? CAR : LONG;
        }
    }

    /** It stands upright on its place and is never turned. */
    boolean sign() {
        return high == 0;
    }

    /** Bigger animals have a bigger sign. */
    static float size(Kind k) {
        return k == Kind.ELEPHANT ? 1.4f : k == Kind.COW || k == Kind.HORSE ? 1.2f : 1;
    }
}
