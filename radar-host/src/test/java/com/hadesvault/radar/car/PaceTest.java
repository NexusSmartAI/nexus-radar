/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PaceTest {
    private static long after(long ms, int share) {
        Pace p = new Pace();
        for (int i = 0; i < 60; i++) p.took(ms);
        return p.next(share);
    }

    @Test
    public void slowPicturesComeSeldom() {
        assertEquals("25 in a second", 40, after(3, 4));
        assertEquals(40, after(10, 4));
        assertEquals("a quarter of the time", 100, after(25, 4), 1);
        assertEquals("but it never stands still", 200, after(3000, 4));
        assertEquals(50, after(25, 2), 1);
    }

    @Test
    public void onePictureChangesLittle() {
        Pace p = new Pace();
        p.took(400);
        assertTrue("the first one makes all its parts", p.next(4) <= 160);
        for (int i = 0; i < 30; i++) p.took(5);
        assertEquals(40, p.next(4));
        p.took(60);
        assertTrue(p.next(4) < 60);
    }

    @Test
    public void aSmallWindowMayBeSlower() {
        assertEquals(66, new Pace(66).next(4));
    }
}
