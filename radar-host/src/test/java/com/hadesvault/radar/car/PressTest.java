/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PressTest {
    @Test
    public void nearIsTrueToScaleAndAllFits() {
        Press p = new Press(2, 20, 5 * Press.METRE);
        assertEquals(0, p.units(0), 0);
        assertEquals(1.5f * Press.METRE, p.units(1.5f), 0.01f);
        assertEquals(5 * Press.METRE, p.units(20), 1);
    }

    /** So the order of two things is right, however little room there is. */
    @Test
    public void fartherIsAlwaysFarther() {
        for (float room : new float[]{0, 30, 200, 800, 5000}) {
            Press p = new Press(3.7f, 12, room);
            float before = -1;
            for (float m = 0; m < 60; m += 0.25f) {
                float u = p.units(m);
                assertTrue(room + " at " + m, u > before);
                assertTrue("never bigger than true", u <= m * Press.METRE + 0.01f);
                before = u;
            }
        }
    }

    @Test
    public void withRoomNothingIsPressed() {
        assertEquals(12 * Press.METRE, new Press(2, 12, 2000).units(12), 0.1f);
    }
}
