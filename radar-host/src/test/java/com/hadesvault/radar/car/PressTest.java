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
        Press p = new Press(5, 20);
        assertEquals(0, p.place(0), 0);
        assertEquals(1.5f, p.place(1.5f), 0.001f);
        assertEquals("three quarters of the room are true", 3.7f, p.place(3.7f), 0.001f);
        assertEquals(5, p.place(20), 0.04f);
    }

    /** So the order of two things is right, however little room there is. */
    @Test
    public void fartherIsAlwaysFarther() {
        for (float room : new float[]{0, 1.2f, 8, 33, 200}) {
            Press p = new Press(room, 12);
            float before = -1;
            for (float m = 0; m < 60; m += 0.25f) {
                float u = p.place(m);
                assertTrue(room + " at " + m, u > before);
                assertTrue("never farther than true", u <= m + 0.001f);
                before = u;
            }
        }
    }

    @Test
    public void withRoomNothingIsPressed() {
        assertEquals(12, new Press(83, 12).place(12), 0.01f);
    }
}
