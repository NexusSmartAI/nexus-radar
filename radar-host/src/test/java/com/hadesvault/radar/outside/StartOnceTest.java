/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class StartOnceTest {
    private static final long S = 1000;
    private final StartOnce.Memory m = new StartOnce.Memory();
    private long slept;

    private boolean take(long boot, boolean told) {
        return m.take(boot, slept, told);
    }

    @Test
    public void theCardAndTheMessageOfAndroidStartItOnlyOnce() {
        assertTrue("the card came first", take(7, false));
        assertFalse("the message of the same start", take(7, true));
        assertTrue("the message came first", take(8, true));
        assertFalse(take(8, false));
        assertFalse("also in a new process", take(8, false));
        assertTrue("the player was started again", take(9, false));
    }

    /** RadarService uses the start up as soon as Radar runs. */
    @Test
    public void aRadarThatTheUserHasStoppedStaysStopped() {
        take(7, false);
        assertFalse(take(7, false));
        assertFalse(take(7, true));
    }

    /** The first player starts only every few days; when the car is parked it sleeps. */
    @Test
    public void aSleepOfThePlayerIsAStartOfTheCar() {
        assertTrue(take(7, false));
        slept = 20_000;
        assertFalse("the engine was off for a moment", take(7, false));
        slept += 8 * 3_600_000;
        assertTrue(take(7, false));
    }

    @Test
    public void aRadarWhoseProcessWasEndedComesBackButNotForEver() {
        long now = 100 * S;
        assertTrue(take(7, true));
        m.began(now, false);
        for (int ends = 0; ends < StartOnce.MOST_ENDS; ends++) {
            now += 30 * S;
            assertTrue("end " + ends, m.mayComeBack(now));
            m.began(now, true);
        }
        assertFalse(m.mayComeBack(now + 30 * S));
        assertTrue("later again", m.mayComeBack(now + StartOnce.ENDS_MS + S));
        m.began(now + 60 * S, false);
        assertTrue("after a tap", m.mayComeBack(now + 90 * S));
        assertEquals(0, m.ends);
    }

    /** The power is cut at the end of each drive, so nobody tells that Radar has ended. That is no fault. */
    @Test
    public void aNormalStartOfTheCarIsNoEnd() {
        for (int drive = 1; drive <= 20; drive++) {
            assertTrue(take(drive, true));
            m.began((20 + drive) * S, false);
            assertEquals("drive " + drive, 0, m.ends);
        }
        long now = 60 * S;
        assertTrue(m.mayComeBack(now));
        m.began(now, true);
        assertEquals(1, m.ends);
    }

    /** The clock of the player begins at 0 with each start, so the time alone does not tell it. */
    @Test
    public void theEndsOfTheLastDriveAreForgotten() {
        assertTrue(take(1, true));
        long now = 20 * S;
        m.began(now, false);
        for (int i = 0; i < StartOnce.MOST_ENDS; i++) m.began(now += S, true);
        assertFalse(m.mayComeBack(now + S));
        assertTrue(take(2, true));
        m.runs = true;
        assertTrue("another drive", m.mayComeBack(now + S));
        for (int i = 0; i < StartOnce.MOST_ENDS; i++) m.began(now += S, true);
        assertFalse(m.mayComeBack(now + S));
        slept += 2 * StartOnce.SLEEP_MS;
        assertTrue("or a long sleep", take(2, false));
        assertTrue(m.mayComeBack(now + S));
    }

    @Test
    public void withoutTheNumberOnlyTheMessageOfAndroidCounts() {
        assertFalse(take(StartOnce.UNKNOWN, false));
        assertTrue(take(StartOnce.UNKNOWN, true));
    }
}
