/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class OwnWayTest {
    private final OwnWay own = new OwnWay();

    @Test
    public void theWayBetweenTwoMoments() {
        own.speed(0, 36);
        own.speed(1000, 72);
        assertEquals(10, own.way(1000) - own.way(0), 1e-6);
        assertEquals(15, own.way(1500) - own.way(500), 1e-4);
        own.speed(2000, 0);
        assertEquals(0, own.way(3000) - own.way(2000), 1e-6);
    }

    @Test
    public void backwardsAndTurning() {
        own.speed(0, -9);
        own.turn(0, 10);
        assertEquals(-2.5, own.way(1000) - own.way(0), 1e-4);
        assertEquals(10, Math.toDegrees(own.turned(1000) - own.turned(0)), 1e-6);
        own.turn(1000, Float.NaN);
        assertEquals(0, own.turned(1900) - own.turned(1000), 1e-6);
    }

    @Test
    public void anOldOrUnknownSpeedIsNoSpeed() {
        assertFalse(own.known(0));
        own.speed(0, 36);
        assertTrue(own.known(2000));
        assertFalse(own.known(4000));
        assertEquals("no farther than it was believed", 30, own.way(60_000) - own.way(0), 1e-3);
        own.speed(5000, Float.NaN);
        assertFalse(own.known(5000));
        assertEquals(0, own.speed(5000), 0);
    }

    /** A moment that comes late must not make the way shorter. */
    @Test
    public void lateNewsDoNotTurnBackTheClock() {
        own.speed(1000, 36);
        own.speed(500, 36);
        assertEquals(10, own.way(2000) - own.way(1000), 1e-4);
        for (int i = 2; i < 300; i++) own.speed(i * 1000, 36);
        assertEquals(10, own.way(299_000) - own.way(298_000), 1e-3);
    }

    /** Speed and turning come from two places, each with its own delay. */
    @Test
    public void newsInMixedOrderKeepTheWay() {
        for (int i = 0; i < 10; i++) {
            own.turn(i * 1000 + 700, 0);
            own.speed(i * 1000, 36);
        }
        assertEquals(80, own.way(9000) - own.way(1000), 1e-3);
        double before = own.way(1000);
        for (long ms = 1000; ms < 9000; ms += 50) {
            assertTrue("back at " + ms, own.way(ms) >= before);
            before = own.way(ms);
        }
    }

    /** News about the turning say nothing about the speed, and the other way round. */
    @Test
    public void oneDoesNotKeepTheOtherAlive() {
        own.speed(0, 36);
        own.turn(0, 10);
        for (int i = 1; i <= 8; i++) own.turn(i * 1000, 0);
        assertFalse(own.known(8000));
        assertEquals("no farther than it was believed", 30, own.way(8000) - own.way(0), 1e-3);
        own.turn(9000, 10);
        for (int i = 9; i <= 12; i++) own.speed(i * 1000, 36);
        assertEquals(0, own.turning(12_000), 0);
        assertEquals(20, Math.toDegrees(own.turned(12_000) - own.turned(9000)), 1e-3);
    }
}
