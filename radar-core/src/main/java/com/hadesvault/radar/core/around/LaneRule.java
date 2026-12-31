/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

/**
 * In which lane one thing is, with a memory, so that it does not jump at a line. The own way is straight ahead, or the bend
 * in which the car turns now; painted lines are not needed. Each lane has a probability from the place and its error. Another
 * lane is taken over after two looks, or at once when it is quite sure. When nothing is sure enough it is {@link Lane#UNCLEAR}.
 */
final class LaneRule {
    /** Half of a usual lane, and from here on it is farther than the next lane. Metres. */
    static final double HALF = 1.85, FAR = 5;
    /** So much farther a thing must go to change between near and far. */
    private static final double MARGIN = 0.4;
    /** What the place does not tell about its error: usual metres, and metres for each metre of distance. */
    private static final double ERROR = 0.15, GROWS = 0.025;
    /** The same for what stands beside the standing car: each camera leans to its own side, and more looks do not cure that. */
    private static final double HELD_ERROR = 0.3;
    /** A bend bends the road aside; so much of that is not sure, and more than so many metres are not believed. */
    private static final double BEND_ERROR = 0.3, BEND_MOST = 5;
    /** Below this speed a turn says nothing about the road. Metres per second. */
    private static final double BEND_FROM = 3;
    /** The smallest circle that a car can drive. */
    private static final double TIGHTEST = 1 / 6.0;
    /** Probabilities: a lane is left below the first, taken after two looks above the second, and at once above the third. */
    private static final double LEAVE = 0.5, TAKE = 0.8, SURE = 0.97;
    /** From here on it can be in the own lane. */
    private static final double POSSIBLE = 0.1;
    /** What comes towards us in the own lane is so much rarer than on its own side; the third side is as rare. */
    private static final double RARE = 0.2;
    /** Metres per second over the ground. */
    private static final double MOVES = 3, STANDS = 2, WALKS = 0.7, CROSSES = 2;
    /** The own car certainly drives. */
    private static final double DRIVES = 2.5;

    /** The side: OWN, LEFT, RIGHT or UNCLEAR. */
    private Lane side;
    private Lane next;
    private int looks;
    private boolean far;
    Way way;
    private double own;

    void clear() {
        side = next = Lane.UNCLEAR;
        looks = 0;
        far = false;
        way = Way.UNKNOWN;
        own = 1;
    }

    /** After each new place of the thing. @param look a new answer of the detector, not only a picture that was followed */
    void update(Body b, OwnWay car, Traffic traffic, double axle, boolean look) {
        way = way(b);
        double bend = bend(b.y - axle, car.speed(b.atMs), car.turning(b.atMs));
        double aside = b.x - bend;
        double error = (b.held ? HELD_ERROR : ERROR) + GROWS * Math.sqrt(b.x * b.x + b.y * b.y);
        double spread = Math.sqrt(b.p[0] + error * error + BEND_ERROR * BEND_ERROR * bend * bend);
        double left = below((-HALF - aside) / spread);
        double right = below((aside - HALF) / spread);
        own = Math.max(0, 1 - left - right);
        if (way == Way.ONCOMING && traffic.oncoming != 0) {
            own *= RARE;
            if (traffic.oncoming > 0) left *= RARE;
            else right *= RARE;
            double all = left + own + right;
            left /= all;
            right /= all;
            own /= all;
        }
        far = Math.abs(aside) > FAR + (far ? -MARGIN : MARGIN);
        Lane best = left > own && left > right ? Lane.LEFT : right > own ? Lane.RIGHT : Lane.OWN;
        double most = Math.max(own, Math.max(left, right));
        if (best != next || most < TAKE) looks = 0;
        next = best;
        if (look && most >= TAKE) looks++;
        if (most >= SURE || looks >= 2) side = best;
        else if (side != Lane.UNCLEAR && (side == Lane.OWN ? own : side == Lane.LEFT ? left : right) < LEAVE) side = Lane.UNCLEAR;
    }

    /** By how many metres the own way goes to the right there. */
    static double bend(double ahead, double speed, double turning) {
        if (Math.abs(speed) < BEND_FROM) return 0;
        double round = Math.max(-TIGHTEST, Math.min(TIGHTEST, turning / speed));
        return Math.max(-BEND_MOST, Math.min(BEND_MOST, round * ahead * ahead / 2));
    }

    /** Share of the usual spread below this value; close enough to the normal distribution. */
    private static double below(double v) {
        return 1 / (1 + Math.exp(-1.702 * v));
    }

    private static Way way(Body b) {
        if (!b.ground || b.hits < 2) return Way.UNKNOWN;
        double along = Math.sqrt(b.p[15]);
        double aside = Math.sqrt(b.p[10]);
        if (Math.abs(b.vx) > CROSSES && Math.abs(b.vx) > 2 * aside && Math.abs(b.vx) > Math.abs(b.vy)) return Way.CROSSING;
        if (Math.abs(b.vy) > MOVES && Math.abs(b.vy) > 1.5 * along) return b.vy > 0 ? Way.SAME : Way.ONCOMING;
        return Math.abs(b.vy) < (b.kind.rolls() ? STANDS : WALKS) && along < STANDS ? Way.STANDING : Way.UNKNOWN;
    }

    Lane lane(Body b, OwnWay car) {
        if (side != Lane.LEFT && side != Lane.RIGHT) return side;
        boolean rests = way == Way.STANDING || way == Way.UNKNOWN && !b.kind.rolls();
        if (rests && Math.abs(car.speed(b.atMs)) > DRIVES) return Lane.ROADSIDE;
        return side == Lane.LEFT ? far ? Lane.FAR_LEFT : Lane.LEFT : far ? Lane.FAR_RIGHT : Lane.RIGHT;
    }

    boolean ownPossible() {
        return side == Lane.OWN || side == Lane.UNCLEAR || own > POSSIBLE;
    }
}
