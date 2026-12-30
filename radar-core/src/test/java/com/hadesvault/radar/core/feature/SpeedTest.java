/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SpeedTest {
    private static final float NO = Float.NaN;
    private final SpeedFilter f = new SpeedFilter();

    private float at(long second, float kmh) {
        return f.position(kmh / 3.6f, 0.5f, 5, second * 1000, second * 1000 + 100);
    }

    @Test
    public void unknownUntilTheFirstGoodAnswer() {
        assertEquals(NO, f.speed(0), 0);
        assertEquals("no speed", NO, f.position(NO, NO, 5, 1000, 1000), 0);
        assertEquals("too rough", NO, f.position(10, NO, 80, 2000, 2000), 0);
        assertEquals("speed too rough", NO, f.position(10, 4, 5, 3000, 3000), 0);
        assertEquals("damaged", NO, f.position(-1, NO, 5, 4000, 4000), 0);
        assertEquals("old", NO, f.position(10, NO, 5, 5000, 9000), 0);
        assertEquals(36, f.position(10, NO, NO, 10_000, 10_000), 0.01f);
    }

    @Test
    public void becomesUnknownWithoutAnswers() {
        assertEquals(50, at(1, 50), 0.01f);
        assertEquals(50, f.speed(3900), 0.01f);
        assertEquals(NO, f.speed(4100), 0);
        assertEquals("a tunnel later", 20, at(60, 20), 0.01f);
    }

    @Test
    public void oneJumpWhileStandingDoesNotCount() {
        at(1, 0);
        at(2, 0);
        at(3, 0.5f);
        assertEquals(0.5f, at(4, 6), 0.01f);
        assertEquals(0.5f, at(5, 0), 0.01f);
        at(6, 6);
        assertEquals("really driving", 6, at(7, 7), 0.01f);
        assertEquals("one answer later", 7, at(8, 20), 0.01f);
        assertEquals("then without delay", 25, at(9, 25), 0.01f);
        assertEquals(30, at(10, 30), 0.01f);
    }

    @Test
    public void impossibleJumpNeedsASecondAnswer() {
        at(1, 30);
        assertEquals(30, at(2, 150), 0.01f);
        assertEquals(31, at(3, 31), 0.01f);
        at(4, 150);
        assertEquals(150, at(5, 150), 0.01f);
    }

    @Test
    public void answersInTheWrongOrderAreIgnored() {
        at(5, 30);
        assertEquals(30, f.position(20, NO, 5, 4000, 5200), 0.01f);
    }

    /** The course of a refused answer must not turn the picture of the road either. */
    @Test
    public void saysWhetherItTookTheAnswer() {
        assertFalse(f.took());
        at(5, 30);
        assertTrue(f.took());
        f.position(8, NO, 5, 4000, 5200);
        assertFalse("older than the last one", f.took());
        f.position(8, NO, 80, 6000, 6100);
        assertFalse("too rough", f.took());
        f.position(8, NO, 5, 6000, 9500);
        assertFalse("too late", f.took());
        f.position(NO, NO, 5, 7000, 7100);
        assertFalse("no speed", f.took());
        at(6, 150);
        assertFalse("not believed yet", f.took());
        at(7, 31);
        assertTrue(f.took());
    }

    @Test
    public void choiceEndsWhenDriving() {
        Motion parking = new Motion(0, Motion.Choice.PARKING);
        assertEquals(Motion.Choice.PARKING, parking.withSpeed(12).choice);
        assertEquals(Motion.Choice.PARKING, parking.withSpeed(NO).choice);
        assertEquals(Motion.Choice.NONE, parking.withSpeed(16).choice);
        Motion reversing = new Motion(0, Motion.Choice.REVERSING);
        assertEquals(Motion.Choice.REVERSING, reversing.withSpeed(9).choice);
        assertEquals(Motion.Choice.NONE, reversing.withSpeed(11).choice);
        assertEquals("does not come back", Motion.Choice.NONE, reversing.withSpeed(11).withSpeed(0).choice);
    }
}
