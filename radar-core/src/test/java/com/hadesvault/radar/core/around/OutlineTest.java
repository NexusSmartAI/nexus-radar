/*
 * Copyright 2027 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class OutlineTest {
    private final Outline o = new Outline();

    /** A car that turns out to be a bus grows away from its near end. */
    @Test
    public void theNearEndRestsWhileItGrows() {
        o.begin(1.7, 4.2);
        o.to(2.5, 11, 0, 3.4, 1000);
        double before = 4.2;
        for (long ms = 1000; ms <= 4000; ms += 50) {
            o.at(ms);
            assertEquals("at " + ms, -2.1, o.y - o.along / 2, 1e-6);
            assertTrue(o.along >= before && o.along - before < 0.5);
            before = o.along;
        }
        assertEquals(11, o.along, 1e-6);
        assertEquals(2.5, o.wide, 1e-6);
    }

    /** The record jumps, the figure slides there. */
    @Test
    public void anotherPlaceIsNoJump() {
        o.begin(1.7, 4.2);
        double record = 0;
        double last = 0;
        for (long ms = 0; ms <= 2000; ms += 50) {
            if (ms == 500) {
                record = 3;
                o.moved(0, 3, ms);
            }
            o.at(ms);
            double drawn = record + o.y;
            assertTrue("at " + ms, Math.abs(drawn - last) <= Outline.SLIDES * 0.05 + 1e-6);
            last = drawn;
        }
        assertEquals(3, last, 1e-6);
    }

    /** Told again on the way, it goes on from where it is. */
    @Test
    public void aNewGoalOnTheWayIsNoJumpEither() {
        o.begin(1.7, 4.2);
        o.to(2.5, 11, 0, 3.4, 0);
        o.at(600);
        double along = o.along;
        double y = o.y;
        o.to(1.7, 4.2, 0, 0, 600);
        o.at(600);
        assertEquals(along, o.along, 1e-6);
        assertEquals(y, o.y, 1e-6);
        o.at(5000);
        assertEquals(4.2, o.along, 1e-6);
    }

    /** A figure far from its thing would be a wrong place, so a long way is done faster. */
    @Test
    public void aLongWayDoesNotTakeLonger() {
        o.begin(1.7, 4.2);
        o.moved(0, -12, 0);
        o.at(0);
        assertEquals(12, o.y, 1e-6);
        o.at((long) Outline.LONGEST_MS);
        assertEquals(0, o.y, 1e-6);
    }

    /** Of two records that become one the older figure goes on. */
    @Test
    public void itGoesOnWithAnotherFigure() {
        Outline other = new Outline();
        other.begin(2.5, 11);
        other.moved(0, 1, 0);
        o.begin(1.7, 4.2);
        o.from(other, 0.5, 2, 0);
        o.at(0);
        assertEquals(11, o.along, 1e-6);
        assertEquals(0.5, o.x, 1e-6);
        assertEquals(1, o.y, 1e-6);
        o.at(5000);
        assertEquals(4.2, o.along, 1e-6);
        assertEquals(0, o.y, 1e-6);
    }
}
