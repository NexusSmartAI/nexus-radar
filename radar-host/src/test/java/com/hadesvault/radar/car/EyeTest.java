/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

/** From the road to the screen. */
public class EyeTest {
    private final Eye e = new Stage(720, 488, 18, true, Stage.Scale.DRIVE).eye;

    @Test
    public void aRowOfPixelsIsAPlaceOnTheRoadAndBack() {
        for (float y = -10; y < 16; y += 0.5f) assertEquals(y, e.ground(e.y(y, 0)), 0.01f);
    }

    @Test
    public void whatIsFartherIsHigherAndSmaller() {
        for (float y = -10; y < 16; y += 0.5f) {
            assertTrue(e.y(y + 0.5f, 0) < e.y(y, 0));
            assertTrue(e.metre(y + 0.5f) < e.metre(y));
            assertTrue("upwards is upwards", e.y(y, 1) < e.y(y, 0));
            assertEquals("straight ahead is straight ahead", e.x, e.x(0, y, 0), 0);
        }
        assertEquals("so wide is one metre", e.metre(4), e.x(1, 4, 0) - e.x(0, 4, 0), 0.01f);
    }

    /** Far above the horizon there is no road, but also no endless number. */
    @Test
    public void theSkyIsFarAway() {
        assertTrue(e.ground(-5000) <= 60 && e.ground(-5000) > 20);
    }

    /** The halo lies around the own car, and no two of its parts touch. */
    @Test
    public void theHaloHasFourPartsAroundTheCar() {
        for (Place p : CarState.SIDES) {
            float[] c = Halo.side(p);
            for (int i = 0; i < c.length; i += 4) {
                assertTrue("not on the car", Math.abs(c[i]) > Stage.CAR_WIDE || Math.abs(c[i + 1]) > Stage.CAR_LONG);
                for (Place q : CarState.SIDES) {
                    if (p == q) continue;
                    float[] o = Halo.side(q);
                    for (int k = 0; k < o.length; k += 4) assertTrue(p + " " + q, Math.hypot(c[i] - o[k], c[i + 1] - o[k + 1]) > 0.25);
                }
            }
            float middleX = c[4 * (c.length / 8)];
            float middleY = c[4 * (c.length / 8) + 1];
            switch (p) {
                case FRONT: assertTrue(middleY > Stage.CAR_LONG); break;
                case REAR: assertTrue(middleY < -Stage.CAR_LONG); break;
                case LEFT: assertTrue(middleX < 0); break;
                default: assertTrue(middleX > 0); break;
            }
        }
    }
}
