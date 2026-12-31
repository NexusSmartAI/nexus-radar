/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.car;

import com.hadesvault.radar.core.source.Place;

/**
 * What the car does now, as far as it decides which views the detector looks at most often. The numbers are shares of all looks
 * in percent. Which view comes first is the wish of the owner of the first car; how far, was chosen with replays of recorded
 * drives: with more for the front on a road, too much of what comes from behind and beside was missed.
 */
public enum Situation {
    //             front rear left right
    REVERSING(10, 50, 20, 20),
    /** Faster than about 20 km/h: the front first. */
    FAST(48, 17, 19, 16),
    /** Slow, or nobody knows how fast: two-wheelers come through on all sides. */
    ALL_ROUND(27, 23, 26, 24),
    PARKED(25, 25, 25, 25);

    /** While reversing, when something comes nearer from one side: this one, and the other one. */
    private static final int COMING = 28, OTHER = 12;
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

    /** The view that matters most, null when there is none. */
    public Place main() {
        return this == REVERSING ? Place.REAR : this == FAST ? Place.FRONT : null;
    }

    /** So many looks in a row may go to other views than the main one. */
    public int others() {
        return this == REVERSING ? 1 : 2;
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

    /** @param coming the side from which something comes nearer, or null; it counts only while reversing */
    public int share(Place p, Place coming) {
        if (this != REVERSING || coming == null || p != Place.LEFT && p != Place.RIGHT) return share(p);
        return p == coming ? COMING : OTHER;
    }
}
