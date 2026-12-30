/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class StartOnceTest {
    private long used = StartOnce.UNKNOWN;
    private long nap;

    /** As take() does it. */
    private boolean take(long boot, boolean told) {
        boolean allowed = StartOnce.allowed(boot, used, nap, told);
        used = boot;
        return allowed;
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
        nap = 20_000;
        assertFalse("the engine was off for a moment", take(7, false));
        nap = 8 * 3_600_000;
        assertTrue(take(7, false));
    }

    @Test
    public void aRadarWhoseProcessWasEndedComesBackButNotForEver() {
        for (int ends = 0; ends < StartOnce.MOST_ENDS; ends++) assertTrue(StartOnce.again(ends, 1000));
        assertFalse(StartOnce.again(StartOnce.MOST_ENDS, 1000));
        assertTrue("later again", StartOnce.again(StartOnce.MOST_ENDS, StartOnce.ENDS_MS + 1));
        assertTrue("the player was started again, its clock begins at 0", StartOnce.again(StartOnce.MOST_ENDS, -5));
    }

    @Test
    public void withoutTheNumberOnlyTheMessageOfAndroidCounts() {
        assertFalse(take(StartOnce.UNKNOWN, false));
        assertTrue(take(StartOnce.UNKNOWN, true));
    }
}
