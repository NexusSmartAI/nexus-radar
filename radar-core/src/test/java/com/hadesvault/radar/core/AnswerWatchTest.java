/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AnswerWatchTest {
    private static final long USEFUL = 2000;
    private final AnswerWatch watch = new AnswerWatch();
    private long now = 1000;

    private boolean gaps(long... all) {
        for (long g : all) watch.answer(now += g, USEFUL, USEFUL);
        return watch.tooSlow(now, USEFUL);
    }

    @Test
    public void oneStallIsNotTooSlow() {
        assertFalse("nothing is known", watch.tooSlow(now, USEFUL));
        assertFalse(gaps(500, 800, 800, 800, 800));
        assertFalse(watch.tooSlow(now + 3500, USEFUL));
        assertFalse(gaps(3500));
        assertFalse(gaps(800, 3500, 800));
    }

    @Test
    public void usuallyLateIsTooSlowAndEndsWithTheFirstGoodAnswer() {
        assertFalse(gaps(500, 800, 800, 2500, 2500));
        assertTrue(gaps(2500));
        assertEquals(2500, watch.gapMs());
        assertFalse("fresh again", gaps(700));
        assertTrue("but it was only one", gaps(2500));
        assertFalse(gaps(700, 700, 700, 2500));
    }

    /** Gaps that are a little too long now and then are no reason, but only a good one ends it. */
    @Test
    public void aViewWithFewLooksHasSomeRoom() {
        for (long g : new long[]{500, 1800, 2300, 2300, 1800, 2300, 2300}) {
            watch.answer(now += g, USEFUL, USEFUL + 500);
            assertFalse(watch.tooSlow(now, USEFUL));
        }
        for (int i = 0; i < 3; i++) watch.answer(now += 2700, USEFUL, USEFUL + 500);
        assertTrue(watch.tooSlow(now, USEFUL));
        watch.answer(now += 2300, USEFUL, USEFUL + 500);
        assertTrue("still too late", watch.tooSlow(now, USEFUL));
        watch.answer(now += 1900, USEFUL, USEFUL + 500);
        assertFalse(watch.tooSlow(now, USEFUL));
    }

    @Test
    public void aVeryLongWaitCountsAtOnce() {
        gaps(500, 800, 800, 800);
        assertFalse(watch.tooSlow(now + USEFUL + AnswerWatch.STALL_MS, USEFUL));
        assertTrue(watch.tooSlow(now + USEFUL + AnswerWatch.STALL_MS + 1, USEFUL));
        assertFalse("with an answer it is over", gaps(6000));
        assertEquals(800, watch.gapMs());
    }

    @Test
    public void theTimeWithoutTurnsIsNoFault() {
        gaps(500, 800, 800, 800);
        now += 60_000;
        assertTrue(watch.tooSlow(now, USEFUL));
        watch.again();
        assertFalse(watch.tooSlow(now, USEFUL));
        assertEquals(0, watch.gapMs());
        assertFalse(gaps(500, 800));
    }

    /** The fourth view has few looks by plan. When the plan changes, its old gaps are not held against it. */
    @Test
    public void eachGapIsMeasuredAgainstItsOwnPlan() {
        for (int i = 0; i < 5; i++) watch.answer(now += 3000, 3800, 3800);
        assertFalse(watch.tooSlow(now, 3800));
        watch.answer(now += 900, USEFUL, USEFUL);
        assertFalse(watch.tooSlow(now, USEFUL));
        watch.answer(now += 900, USEFUL, USEFUL);
        assertFalse(watch.tooSlow(now, USEFUL));
    }
}
