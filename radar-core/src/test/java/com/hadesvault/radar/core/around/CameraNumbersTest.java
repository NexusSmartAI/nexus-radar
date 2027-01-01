/*
 * Copyright 2027 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

/** What each camera sees of the road around the car. */
public class CameraNumbersTest {
    private static double seen(Place p, double x, double y) {
        return Street.CAR.of(p).sees(x, y, 0.85, 2.1);
    }

    @Test
    public void everyCameraSeesItsOwnSide() {
        assertEquals(1, seen(Place.FRONT, 0, 8), 0);
        assertEquals(1, seen(Place.REAR, 0, -8), 0);
        assertEquals(1, seen(Place.LEFT, -4, 0.5), 0);
        assertEquals(1, seen(Place.RIGHT, 4, 0.5), 0);
        assertEquals(0, seen(Place.FRONT, 0, -8), 0);
        assertEquals(0, seen(Place.REAR, 0, 8), 0);
        assertEquals(0, seen(Place.LEFT, 4, 0), 0);
        assertEquals(0, seen(Place.RIGHT, -4, 0), 0);
    }

    /** What stands very near is below the picture. */
    @Test
    public void theRoadAtTheBumperIsHidden() {
        CameraNumbers front = Street.CAR.of(Place.FRONT);
        double reach = front.height / Math.tan(Math.toRadians(front.sees(0)));
        assertEquals(1, front.sees(0, front.y + reach + 0.4, 0.3, 0.3), 0);
        assertEquals(0, front.sees(0, front.y + reach + 0.1, 0.3, 0.3), 0);
    }

    @Test
    public void betweenTwoNumbersOfTheTable() {
        CameraNumbers c = new CameraNumbers(1, 30, 0, 0, 270, 0, 0, 480, 270, 0, 0).seeing(-1, 20, 40, 30, -1);
        assertEquals(40, c.sees(0), 1e-9);
        assertEquals(30, c.sees(-22.5), 1e-9);
        assertEquals(35, c.sees(22.5), 1e-9);
        assertEquals(30, c.sees(45), 1e-9);
        assertTrue("half of it is hidden", c.sees(60) < 0);
        assertTrue(c.sees(91) < 0 && c.sees(-91) < 0);
    }

    /** Another car without a table: as far to the sides as the detector is good. */
    @Test
    public void withoutATable() {
        CameraNumbers c = new CameraNumbers(1, 30, 0, 90, 270, 0, 0, 480, 270, 0.9, 0);
        assertEquals(1, c.sees(5, 0, 0.5, 0.5), 0);
        assertEquals(0, c.sees(3, 8, 0.5, 0.5), 0);
    }

    /** From the front to the side: for a moment both see it, so that it can be handed over. */
    @Test
    public void nothingIsBetweenFrontAndSide() {
        for (double x : new double[]{-3.5, 3.5}) {
            Place side = x < 0 ? Place.LEFT : Place.RIGHT;
            boolean both = false;
            for (double y = 10; y > -10; y -= 0.25) {
                double f = seen(Place.FRONT, x, y), s = seen(side, x, y), r = seen(Place.REAR, x, y);
                assertTrue("at " + x + " " + y, Math.max(f, Math.max(s, r)) >= 0.5);
                both |= f >= 0.4 && s >= 0.4;
            }
            assertTrue(both);
        }
    }
}
