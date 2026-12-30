/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CourseTest {
    private final Course course = new Course();

    @Test
    public void rightIsAboveZeroAlsoOverNorth() {
        assertUnknown(course.turn(350, 30, false, 1000));
        assertEquals(20, course.turn(10, 30, false, 2000), 1e-3);
        assertEquals(-10, course.turn(350, 30, false, 4000), 1e-3);
    }

    @Test
    public void slowItIsNotKnown() {
        course.turn(10, 30, false, 0);
        assertUnknown(course.turn(20, 7, false, 1000));
        assertUnknown("the next one has nothing to compare with", course.turn(30, 30, false, 2000));
        assertEquals(5, course.turn(35, 30, false, 3000), 1e-3);
        assertUnknown(course.turn(Float.NaN, 30, false, 4000));
        assertUnknown(course.turn(40, Float.NaN, false, 5000));
    }

    /** Backwards GPS tells the way of the tail. The car has not turned around in one second. */
    @Test
    public void backwardsIsNoTurnAround() {
        course.turn(90, 9, false, 0);
        assertUnknown(course.turn(270, 9, true, 1000));
        assertEquals("the front turns as the tail does", 12, course.turn(282, 9, true, 2000), 1e-3);
        assertUnknown(course.turn(100, 9, false, 3000));
    }

    @Test
    public void faultsAndGaps() {
        course.turn(0, 30, false, 0);
        assertUnknown("no car turns so fast", course.turn(170, 30, false, 1000));
        assertUnknown("too long ago", course.turn(180, 30, false, 5000));
        assertUnknown("the same moment again", course.turn(181, 30, false, 5001));
        assertEquals(10, course.turn(190, 30, false, 6000), 1e-3);
    }

    private static void assertUnknown(float turn) {
        assertUnknown("", turn);
    }

    private static void assertUnknown(String what, float turn) {
        assertTrue(what + " " + turn, Float.isNaN(turn));
    }
}
