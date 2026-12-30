/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.detect.Kind;

import org.junit.Before;
import org.junit.Test;

public class LaneRuleTest {
    private final OwnWay own = new OwnWay();
    private final Body b = new Body();
    private Traffic traffic = Traffic.LEFT_HAND;

    @Before
    public void drive() {
        own.speed(0, 36);
        Spot s = new Spot();
        s.kind = Kind.CAR;
        s.score = 0.9f;
        s.fits = true;
        s.xx = s.yy = 0.1;
        b.begin(1, s, 0, 0, own);
        b.hits = 5;
    }

    private Lane at(double x, double y, double vy, double error, int looks) {
        b.x = x;
        b.y = y;
        b.vy = vy;
        b.p[0] = error * error;
        b.p[15] = 1;
        for (int i = 0; i < looks; i++) b.lane.update(b, own, traffic, -1.25, true);
        return b.lane.lane(b, own);
    }

    @Test
    public void theLanes() {
        assertEquals(Lane.OWN, at(0, 8, 10, 0.3, 1));
        assertEquals(Lane.RIGHT, at(3.4, 8, -10, 0.3, 2));
        assertEquals(Way.ONCOMING, b.lane.way);
        assertEquals(Lane.FAR_RIGHT, at(6.8, 8, -10, 0.3, 2));
        assertEquals(Lane.LEFT, at(-3.4, 8, 10, 0.3, 2));
        assertEquals(Way.SAME, b.lane.way);
        assertEquals(Lane.ROADSIDE, at(-3.4, 8, 0, 0.3, 2));
        assertEquals(Way.STANDING, b.lane.way);
    }

    /** In a queue everything stands; there a thing beside the car is in its lane. */
    @Test
    public void aStandingCarHasNoRoadside() {
        own.speed(1000, 0);
        b.atMs = 1000;
        assertEquals(Lane.LEFT, at(-3.4, 2, 0, 0.3, 2));
    }

    @Test
    public void itDoesNotJumpAtTheLine() {
        assertEquals(Lane.RIGHT, at(2.6, 8, 10, 0.3, 2));
        for (int i = 0; i < 20; i++) assertNotEquals(Lane.OWN, at(1.7 + (i % 2 == 0 ? -0.15 : 0.15), 8, 10, 0.3, 1));
        assertEquals("but it goes over", Lane.OWN, at(0.5, 8, 10, 0.3, 2));
    }

    @Test
    public void oneDoubtfulLookChangesNothing() {
        assertEquals(Lane.OWN, at(0, 8, 10, 0.3, 2));
        assertEquals(Lane.OWN, at(1.6, 8, 10, 0.6, 1));
        assertEquals(Lane.RIGHT, at(3.4, 8, 10, 0.3, 1));
    }

    @Test
    public void whatIsNotClearSaysSo() {
        assertEquals(Lane.UNCLEAR, at(1.7, 8, 10, 1, 5));
        assertTrue(b.lane.ownPossible());
        assertEquals(Lane.UNCLEAR, at(0, 18, 10, 3, 5));
        assertTrue(b.lane.ownPossible());
        assertEquals(Lane.RIGHT, at(4, 8, 10, 0.3, 2));
        assertFalse(b.lane.ownPossible());
    }

    /** Where one drives on the left, what comes towards us is on the right. A doubtful place is then no longer doubtful. */
    @Test
    public void oncomingTrafficHasItsSide() {
        assertEquals(Lane.RIGHT, at(1.8, 9, -10, 0.8, 3));
        traffic = Traffic.RIGHT_HAND;
        b.lane.clear();
        assertNotEquals(Lane.RIGHT, at(1.8, 9, -10, 0.8, 3));
        b.lane.clear();
        assertEquals(Lane.LEFT, at(-1.8, 9, -10, 0.8, 3));
        traffic = Traffic.UNKNOWN;
        b.lane.clear();
        assertEquals(Lane.UNCLEAR, at(-1.8, 9, -10, 0.8, 3));
        assertEquals("surely in the own lane it stays there", Lane.OWN, at(0, 9, -10, 0.3, 2));
    }

    /** 50 m around: 10 m ahead the road is 1 m farther to the side. */
    @Test
    public void inABendTheRoadIsNotStraightAhead() {
        assertEquals(1.0, LaneRule.bend(10, 10, 0.2), 1e-6);
        assertEquals(-1.0, LaneRule.bend(-10, 10, -0.2), 1e-6);
        assertEquals("standing it says nothing", 0, LaneRule.bend(10, 1, 0.2), 0);
        assertEquals(Lane.RIGHT, at(2.7, 14, 10, 0.3, 2));
        own.turn(0, (float) Math.toDegrees(0.2));
        b.lane.clear();
        assertEquals(Lane.OWN, at(2.4, 14, 10, 0.3, 2));
    }

    @Test
    public void withoutASpeedNobodyKnowsHowItMoves() {
        own.speed(0, Float.NaN);
        b.ground = false;
        assertEquals(Lane.RIGHT, at(3.4, 8, -10, 0.3, 2));
        assertEquals(Way.UNKNOWN, b.lane.way);
    }

    @Test
    public void peopleBesideTheRoad() {
        b.kind = Kind.PERSON;
        assertEquals(Lane.ROADSIDE, at(-2.8, 6, 1.2, 0.3, 2));
        assertEquals(Lane.OWN, at(-1, 6, 1.2, 0.3, 2));
    }
}
