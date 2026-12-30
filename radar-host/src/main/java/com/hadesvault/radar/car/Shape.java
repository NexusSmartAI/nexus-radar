/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

/**
 * The parts of the drawn things, all seen from above with their front up and their middle at 0, 0. A car is 116 wide
 * and 244 long. Only {@link Figure} puts them together, so no other class needs to know which parts belong to what.
 */
enum Shape {
    CAR_WHEELS("M -55 -78 L -55 -34 M 55 -78 L 55 -34 M -55 54 L -55 98 M 55 54 L 55 98"),
    CAR_BODY("M 0 -122 C 30 -122 50 -114 54 -90 L 58 -30 L 58 80 C 58 108 44 122 0 122 C -44 122 -58 108 -58 80"
            + " L -58 -30 L -54 -90 C -50 -114 -30 -122 0 -122 Z"
            + " M -58 -24 L -72 -30 L -72 -18 L -58 -18 Z M 58 -24 L 72 -30 L 72 -18 L 58 -18 Z"),
    CAR_GLASS("M -44 -36 C -14.7 -52 14.7 -52 44 -36 L 35 -2 L -35 -2 Z M -34 72 L 34 72 L 42 96 C 14 104 -14 104 -42 96 Z"
            + " M -48 -24 L -40 4 L -40 66 L -48 86 Z M 48 -24 L 40 4 L 40 66 L 48 86 Z"),
    CAR_FRONT_LIGHTS("M -42 -108 L -26 -114 M 42 -108 L 26 -114"),
    CAR_REAR_LIGHTS("M -46 112 L -32 117 M 46 112 L 32 117"),

    BUS_WHEELS("M -55 -118 L -55 -78 M 55 -118 L 55 -78 M -55 84 L -55 124 M 55 84 L 55 124"),
    BUS_BODY("M -44 -160 L 44 -160 C 54 -160 58 -154 58 -144 L 58 146 C 58 156 54 160 44 160 L -44 160"
            + " C -54 160 -58 156 -58 146 L -58 -144 C -58 -154 -54 -160 -44 -160 Z"
            + " M -58 -138 L -74 -146 L -74 -128 L -58 -126 Z M 58 -138 L 74 -146 L 74 -128 L 58 -126 Z"),
    BUS_GLASS("M -48 -150 L 48 -150 L 44 -128 L -44 -128 Z M -28 -88 L 28 -88 L 28 -40 L -28 -40 Z"
            + " M -28 40 L 28 40 L 28 88 L -28 88 Z"),

    TRUCK_WHEELS("M -55 -112 L -55 -74 M 55 -112 L 55 -74 M -57 72 L -57 128 M 57 72 L 57 128"),
    TRUCK_CAB("M -40 -150 L 40 -150 C 50 -150 54 -146 54 -136 L 54 -76 L -54 -76 L -54 -136 C -54 -146 -50 -150 -40 -150 Z"
            + " M -54 -126 L -72 -134 L -72 -114 L -54 -112 Z M 54 -126 L 72 -134 L 72 -114 L 54 -112 Z"),
    TRUCK_BOX("M -60 -66 L 60 -66 L 60 150 L -60 150 Z"),
    TRUCK_GLASS("M -44 -138 L 44 -138 L 40 -114 L -40 -114 Z"),
    TRUCK_LINES("M -60 -12 L 60 -12 M -60 42 L 60 42 M -60 96 L 60 96"),

    /** Any vehicle: only its outline. */
    VEHICLE_BODY("M -36 -122 L 36 -122 C 50 -122 58 -114 58 -100 L 58 100 C 58 114 50 122 36 122 L -36 122"
            + " C -50 122 -58 114 -58 100 L -58 -100 C -58 -114 -50 -122 -36 -122 Z"),
    VEHICLE_GLASS("M -42 -84 L 42 -84 L 36 -54 L -36 -54 Z"),
    VAN_GLASS("M -46 -100 L 46 -100 L 38 -66 L -38 -66 Z M -34 98 L 34 98 L 38 110 L -38 110 Z"),
    THREE_WHEELER_WHEELS("M 0 -96 L 0 -72 M -42 40 L -42 74 M 42 40 L 42 74"),
    THREE_WHEELER_BODY("M 0 -88 C 18 -88 24 -76 30 -56 L 44 -20 L 44 72 C 44 82 38 88 28 88 L -28 88 C -38 88 -44 82 -44 72"
            + " L -44 -20 L -30 -56 C -24 -76 -18 -88 0 -88 Z"),
    THREE_WHEELER_ROOF("M -32 -20 L 32 -20 L 32 72 L -32 72 Z"),
    /** Anything that stands there: a box from above. */
    THING("M -22 -30 L 22 -30 C 27 -30 30 -27 30 -22 L 30 22 C 30 27 27 30 22 30 L -22 30 C -27 30 -30 27 -30 22"
            + " L -30 -22 C -30 -27 -27 -30 -22 -30 Z"),
    THING_LINES("M -17 -17 L 17 17 M 17 -17 L -17 17"),

    TRAIN_BODY("M 0 -180 C 34 -180 56 -160 56 -120 L 56 180 L -56 180 L -56 -120 C -56 -160 -34 -180 0 -180 Z"),
    TRAIN_GLASS("M -36 -132 C -30 -158 30 -158 36 -132 L 32 -112 L -32 -112 Z M -22 -70 L 22 -70 L 22 40 L -22 40 Z"
            + " M -22 80 L 22 80 L 22 150 L -22 150 Z"),

    CYCLE_WHEELS("M 0 -55 L 0 -26 M 0 28 L 0 55"),
    /** With the handlebar. */
    CYCLE_FRAME("M 0 -30 L 0 32 M -23 -23 L 23 -23"),
    MOTORCYCLE_TANK("M 0 -36 C 13 -36 15 -20 13 -4 L 11 40 C 8 48 -8 48 -11 40 L -13 -4 C -15 -20 -13 -36 0 -36 Z"),
    /** Whoever rides, on a bicycle or a motorcycle: the shoulders, and the arms to the handlebar. */
    RIDER("M 0 -4 C 12.7 -4 23 1.4 23 8 C 23 14.6 12.7 20 0 20 C -12.7 20 -23 14.6 -23 8 C -23 1.4 -12.7 -4 0 -4 Z"),
    RIDER_ARMS("M -18 4 L -21 -18 M 18 4 L 21 -18"),
    RIDER_HEAD("M 0 -7 C 6.1 -7 11 -2.1 11 4 C 11 10.1 6.1 15 0 15 C -6.1 15 -11 10.1 -11 4 C -11 -2.1 -6.1 -7 0 -7 Z"),

    /** A person who walks: the shoulders, one foot and one arm in front, and the head. */
    PERSON_STEP("M -12 0 L -12 -25 M 12 0 L 12 25"),
    PERSON_ARMS("M 29 -2 L 27 -18 M -29 2 L -27 18"),
    PERSON_SHOULDERS("M 0 -16 C 18.8 -16 34 -8.8 34 0 C 34 8.8 18.8 16 0 16 C -18.8 16 -34 8.8 -34 0 C -34 -8.8 -18.8 -16 0 -16 Z"),
    PERSON_HEAD("M 0 -15 C 7.2 -15 13 -9.2 13 -2 C 13 5.2 7.2 11 0 11 C -7.2 11 -13 5.2 -13 -2 C -13 -9.2 -7.2 -15 0 -15 Z"),

    /** Something moved, and nobody knows what: a round spot with a question mark, and signs of movement at its sides. */
    MOVED_SPOT("M 0 -27 C 14.9 -27 27 -14.9 27 0 C 27 14.9 14.9 27 0 27 C -14.9 27 -27 14.9 -27 0 C -27 -14.9 -14.9 -27 0 -27 Z"),
    MOVED_QUESTION("M -9 -6 C -9 -19 10 -19 10 -7 C 10 0 0 0 0 7"),
    MOVED_POINT("M 0 12.6 C 1.9 12.6 3.4 14.1 3.4 16 C 3.4 17.9 1.9 19.4 0 19.4 C -1.9 19.4 -3.4 17.9 -3.4 16"
            + " C -3.4 14.1 -1.9 12.6 0 12.6 Z"),
    MOVED_LINES("M -36 -19 C -44 -8 -44 8 -36 19 M 36 -19 C 44 -8 44 8 36 19"),

    ANIMAL_LEGS("M -17 -22 L -22 -30 M 17 -22 L 22 -30 M -17 26 L -22 34 M 17 26 L 22 34 M 0 40 C 2 50 8 52 10 58"),
    ANIMAL_BODY("M 0 -34 C 15 -34 20 -22 18 -6 C 16 6 20 14 20 24 C 20 38 10 44 0 44 C -10 44 -20 38 -20 24"
            + " C -20 14 -16 6 -18 -6 C -20 -22 -15 -34 0 -34 Z"),
    ANIMAL_HEAD("M 0 -60 C 8 -60 11 -52 12 -44 L 19 -39 L 11 -36 C 9 -28 -9 -28 -11 -36 L -19 -39 L -12 -44"
            + " C -11 -52 -8 -60 0 -60 Z"),
    ELEPHANT_EARS("M -9 -48 C -36 -66 -42 -30 -13 -30 Z M 9 -48 C 36 -66 42 -30 13 -30 Z"),
    ELEPHANT_TRUNK("M 0 -54 C 0 -64 0 -70 7 -76"),

    /** The sign that Radar has no pictures at all: a crossed-out camera. */
    CAMERA("M -26 -18 L 10 -18 C 14 -18 17 -15 17 -11 L 17 11 C 17 15 14 18 10 18 L -26 18 C -30 18 -33 15 -33 11"
            + " L -33 -11 C -33 -15 -30 -18 -26 -18 Z M 21 -4 L 34 -14 L 34 14 L 21 4 Z"),
    CROSSED_OUT("M -30 -30 L 30 30");

    final String path;

    Shape(String path) {
        this.path = path;
    }
}
