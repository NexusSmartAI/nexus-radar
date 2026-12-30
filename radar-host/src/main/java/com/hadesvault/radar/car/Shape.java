/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

/**
 * The drawn things, all seen from above with their front up and their middle at 0, 0. A car is 116 wide and 244 long.
 * The person is the only one seen from the side, because nobody knows a person from above.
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
    /** Anything that stands there. */
    THING("M 0 -34 L 34 0 L 0 34 L -34 0 Z"),

    TRAIN_BODY("M 0 -180 C 34 -180 56 -160 56 -120 L 56 180 L -56 180 L -56 -120 C -56 -160 -34 -180 0 -180 Z"),
    TRAIN_GLASS("M -36 -132 C -30 -158 30 -158 36 -132 L 32 -112 L -32 -112 Z M -22 -70 L 22 -70 L 22 40 L -22 40 Z"
            + " M -22 80 L 22 80 L 22 150 L -22 150 Z"),

    CYCLE_WHEELS("M 0 -54 L 0 -26 M 0 26 L 0 54"),
    CYCLE_FRAME("M 0 -30 L 0 30 M -20 -24 L 20 -24"),
    /** Whoever rides, on a bicycle or a motorcycle. */
    RIDER("M -22 6 C -7.3 -8.7 7.3 -8.7 22 6 L 16 20 L -16 20 Z"),
    MOTORCYCLE_TANK("M 0 -36 C 13 -36 15 -20 13 -4 L 11 34 C 8 42 -8 42 -11 34 L -13 -4 C -15 -20 -13 -36 0 -36 Z"),

    PERSON("M 0 -12 L 0 16 M 0 16 L -13 44 M 0 16 L 14 43 M 0 -6 L -18 11 M 0 -6 L 19 8"),

    ANIMAL_LEGS("M -17 -22 L -22 -30 M 17 -22 L 22 -30 M -17 26 L -22 34 M 17 26 L 22 34 M 0 40 C 2 50 8 52 10 58"),
    ANIMAL_BODY("M 0 -34 C 15 -34 20 -22 18 -6 C 16 6 20 14 20 24 C 20 38 10 44 0 44 C -10 44 -20 38 -20 24"
            + " C -20 14 -16 6 -18 -6 C -20 -22 -15 -34 0 -34 Z"),
    ANIMAL_HEAD("M 0 -60 C 8 -60 11 -52 12 -44 L 19 -39 L 11 -36 C 9 -28 -9 -28 -11 -36 L -19 -39 L -12 -44"
            + " C -11 -52 -8 -60 0 -60 Z"),
    ELEPHANT_EARS("M -9 -48 C -36 -66 -42 -30 -13 -30 Z M 9 -48 C 36 -66 42 -30 13 -30 Z"),
    ELEPHANT_TRUNK("M 0 -54 C 0 -64 0 -70 7 -76");

    final String path;

    Shape(String path) {
        this.path = path;
    }
}
