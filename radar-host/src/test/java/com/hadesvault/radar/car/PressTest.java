/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PressTest {
    private static final float METRE = 24;

    @Test
    public void nearIsTrueToScaleAndAllFits() {
        Press p = new Press(5 * METRE, METRE, 20);
        assertEquals(0, p.pixels(0), 0);
        assertEquals(1.5f * METRE, p.pixels(1.5f), 0.01f);
        assertEquals("three quarters of the room are true", 3.7f * METRE, p.pixels(3.7f), 0.01f);
        assertEquals(5 * METRE, p.pixels(20), 1);
    }

    /** So the order of two things is right, however little room there is. */
    @Test
    public void fartherIsAlwaysFarther() {
        for (float room : new float[]{0, 30, 200, 800, 5000}) {
            Press p = new Press(room, METRE, 12);
            float before = -1;
            for (float m = 0; m < 60; m += 0.25f) {
                float u = p.pixels(m);
                assertTrue(room + " at " + m, u > before);
                assertTrue("never bigger than true", u <= m * METRE + 0.01f);
                before = u;
            }
        }
    }

    @Test
    public void withRoomNothingIsPressed() {
        assertEquals(12 * METRE, new Press(2000, METRE, 12).pixels(12), 0.1f);
    }
}
