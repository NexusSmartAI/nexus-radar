/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.car;

import com.hadesvault.radar.core.source.Place;

/**
 * What the car does now, as far as it decides which views the detector looks at most often. The numbers are shares of all looks
 * in percent. The order of the views in each row was chosen by the owner of the first car.
 */
public enum Situation {
    //             front rear left right
    REVERSING(10, 50, 22, 18),
    NORMAL(42, 13, 25, 20),
    /** Slow, with vehicles close on two sides or more: two-wheelers come through on the left and on the right. */
    HEAVY_TRAFFIC(18, 22, 32, 28),
    PARKED(25, 25, 25, 25);

    /** One picture of the whole surroundings is as important as a side. */
    private static final int TOP = 25;
    private static final int INSIDE = 5;

    private final int front, rear, left, right;

    Situation(int front, int rear, int left, int right) {
        this.front = front;
        this.rear = rear;
        this.left = left;
        this.right = right;
    }

    /** Share of the looks when all four sides have a view; with fewer views each one gets more. */
    public int share(Place p) {
        switch (p) {
            case FRONT: return front;
            case REAR: return rear;
            case LEFT: return left;
            case RIGHT: return right;
            case TOP: return TOP;
            default: return INSIDE;
        }
    }
}
