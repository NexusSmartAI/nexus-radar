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
}
