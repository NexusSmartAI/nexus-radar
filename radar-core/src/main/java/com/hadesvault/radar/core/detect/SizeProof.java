/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

/**
 * Asks for a proof before a name of a model is believed that was not trained for these roads. It calls most three-wheelers a bus
 * or a lorry and is sure of it, so its own values cannot tell. But a bus is higher and longer than any three-wheeler, and a car
 * is lower than it is wide. Without the proof the plain word stays. Measured, see MODEL_CARD.md.
 */
final class SizeProof {
    /** Metres, as {@link WideView#measure} finds them. Long walls are wide too, so the width alone proves nothing. */
    static final float BUS_TALL = 2.2f, BUS_WIDE = 3, TRUCK_TALL = 2.6f;
    static final float CAR_TALL = 1.65f, CAR_WIDE = 4.2f;
    /** Beyond these it is surely not one, whatever it was called before. */
    static final float BIG_LEAST = 2, CAR_MOST_TALL = 1.8f, CAR_MOST_WIDE = 5;
    /** Height compared with the width. */
    static final float CAR_SHAPE = 0.85f;
    static final float CATTLE_TALL = 1.2f;
    /** Degrees. Of the lower "cars" nearly every second one was a van, a three-wheeler, a bus or a wall. */
    static final float CAR_SEEN = 8;
    /** How sure the model must be that there is a thing of its class, and of the class alone. */
    static final float BIG_SCORE = 0.5f, BUS_VALUE = 0.85f, CAR_VALUE = 0.7f;
    /** Nobody fills so much of the strip from side to side: it is the wall beside the parked car. */
    static final float PERSON_WIDE = 0.8f;
    /** Share of the strip. Wider things are mostly walls, or the road itself, unless the model is so much surer. */
    static final float VERY_WIDE = 0.6f, WIDE_DOUBT = 0.15f;

    private SizeProof() {
    }

    /**
     * Also notes in d what it is surely not, and how much surer the model must be.
     *
     * @param view   null when the picture was not made straight. Then, and with a lens that was not measured, only the shape is known
     * @param aspect width of the picture that the detector got, compared with its height
     * @return null when it is nothing at all
     */
    static Kind check(Kind kind, Detection d, WideView view, float aspect) {
        if (view == null || !view.measured) return withoutSize(kind, d, aspect);
        view.measure(d);
        boolean veryWide = d.right - d.left > VERY_WIDE;
        if (kind.group == Kind.Group.VEHICLE) {
            d.notCar = view.tall > CAR_MOST_TALL || view.wide > CAR_MOST_WIDE;
            d.notBig = view.exact && view.tall < BIG_LEAST;
            if (veryWide) d.doubt = Math.max(d.doubt, WIDE_DOUBT);
        }
        switch (kind) {
            case PERSON:
                return d.right - d.left > PERSON_WIDE ? Kind.OBJECT : kind;
            case CAR:
                return view.high(d) >= CAR_SEEN && view.tall <= CAR_TALL && view.wide <= CAR_WIDE
                        && view.tall <= CAR_SHAPE * view.wide && d.bestValues[0] >= CAR_VALUE ? kind : Kind.VEHICLE;
            // All long "trains" were walls and fences, the short ones other vehicles. The doubt of the train stays.
            case TRAIN:
                return veryWide ? Kind.OBJECT : Kind.VEHICLE;
            case BUS:
                return view.tall >= BUS_TALL && view.wide >= BUS_WIDE && d.score >= BIG_SCORE && d.bestValues[0] >= BUS_VALUE
                        ? kind : Kind.VEHICLE;
            case TRUCK:
                return view.tall >= TRUCK_TALL && d.score >= BIG_SCORE ? kind : Kind.VEHICLE;
            // The only "horse" of the recordings was a dog.
            case COW: case HORSE:
                return view.exact && view.tall >= CATTLE_TALL ? kind : Kind.ANIMAL;
            // The "elephants" were walls and pillars. It may be a real one, so it is still an animal; how long, see Track.
            case SHEEP: case ELEPHANT:
                return Kind.ANIMAL;
            // They hang or stand higher than the camera. What reaches below the horizon is a person, a lamp of a car or a board.
            case TRAFFIC_LIGHT: case STOP_SIGN: case ROAD_SIGN:
                return view.aboveHorizon(d) ? kind : null;
            default:
                return kind;
        }
    }

    private static Kind withoutSize(Kind kind, Detection d, float aspect) {
        switch (kind) {
            case CAR:
                return d.bottom - d.top <= CAR_SHAPE * (d.right - d.left) * aspect ? kind : Kind.VEHICLE;
            case BUS: case TRUCK: case TRAIN:
                return Kind.VEHICLE;
            case COW: case HORSE: case ELEPHANT: case SHEEP:
                return Kind.ANIMAL;
            default:
                return kind;
        }
    }
}
