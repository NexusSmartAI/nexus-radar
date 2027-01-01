/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Each new object is a new start of the process. */
public class ChipTrialTest {
    private int kept;
    private final ChipTrial.Store store = new ChipTrial.Store() {
        @Override
        public int trials() {
            return kept;
        }

        @Override
        public void trials(int n) {
            kept = n;
        }
    };

    private ChipTrial draws(int pictures, long ms) {
        ChipTrial t = new ChipTrial(store);
        for (int i = 0; i < pictures; i++) if (t.use(i * 40L)) t.drew(ms, i * 40L);
        return t;
    }

    @Test
    public void whatGoesWellIsUsedAtEachStart() {
        for (int i = 0; i < 5; i++) {
            assertTrue(draws(200, 8).use(9000));
            assertEquals(0, kept);
        }
    }

    /** The driver ends the process with the first pictures. */
    @Test
    public void twoStartsWithoutAnEndAreEnough() {
        draws(3, 8);
        draws(1, 8);
        assertFalse(draws(1, 8).use(0));
        assertFalse("and it stays so", draws(1, 8).use(0));
    }

    @Test
    public void aPanelThatIsClosedSoonSaysNothing() {
        for (int i = 0; i < 9; i++) {
            ChipTrial t = draws(3, 8);
            t.ended();
            assertTrue(t.use(0));
            t.ended();
        }
        assertEquals(0, kept);
    }

    @Test
    public void slowOrFaultyIsNeverTriedAgain() {
        assertFalse(draws(60, 90).use(9000));
        assertFalse(draws(1, 8).use(0));
        kept = 0;
        ChipTrial t = draws(500, 8);
        t.failed();
        t.ended();
        assertFalse(t.use(30_000));
        assertFalse(draws(1, 8).use(0));
    }

    @Test
    public void oneSlowPictureIsNoReason() {
        ChipTrial t = draws(30, 8);
        t.drew(900, 1300);
        for (int i = 0; i < 100; i++) t.drew(8, 1400 + i * 40);
        assertTrue(t.use(9000));
    }

    /** The player can stop for seconds, whoever draws. */
    @Test
    public void oneLongStallIsNoReasonEither() {
        ChipTrial t = draws(1000, 8);
        t.drew(2200, 42_200);
        for (int i = 0; i < 100; i++) t.drew(8, 42_240 + i * 40);
        assertTrue(t.use(50_000));
        assertEquals(0, kept);
    }

    /** One picture in two seconds, and then the power is cut, as in every car. */
    @Test
    public void shortTripsOnAStillRoadAreNoFailedTrials() {
        for (int trip = 0; trip < 4; trip++) {
            ChipTrial t = new ChipTrial(store);
            for (long now = 0; now < 14_000; now += 2000) {
                assertTrue(t.use(now));
                t.drew(8, now);
            }
        }
        assertEquals(0, kept);
    }
}
