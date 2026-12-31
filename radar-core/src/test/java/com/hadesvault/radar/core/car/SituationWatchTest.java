/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

public class SituationWatchTest {
    private final SituationWatch watch = new SituationWatch();
    private long now = 50_000;

    /** So many seconds with this speed. */
    private Situation drive(float kmh, double seconds) {
        for (int i = 0; i < seconds * 4; i++) {
            now += 250;
            watch.motion(new Motion(kmh, Motion.Choice.NONE), false, now);
        }
        return watch.now(now);
    }

    @Test
    public void theLimitIsTwentyWithSomeRoom() {
        assertEquals(Situation.ALL_ROUND, drive(19, 60));
        assertEquals("a moment", Situation.ALL_ROUND, drive(23, 0.75));
        assertEquals(Situation.ALL_ROUND, drive(21, 5));
        assertEquals("not yet", Situation.ALL_ROUND, drive(23, 1));
        assertEquals(Situation.FAST, drive(23, 0.5));
        assertEquals(Situation.FAST, drive(17, 60));
        assertEquals("at once", Situation.ALL_ROUND, drive(16, 0.25));
        assertEquals(Situation.ALL_ROUND, drive(21, 60));
    }

    @Test
    public void nineteenToSixteenChangesTwice() {
        int changes = 0;
        Situation before = drive(10, 1);
        for (float kmh : new float[]{19, 21, 23, 19, 16}) {
            for (int i = 0; i < 12; i++) {
                Situation s = drive(kmh, 0.25);
                if (s != before) changes++;
                before = s;
            }
        }
        assertEquals(2, changes);
    }

    /** GPS answers once a second and tells only changes. */
    @Test
    public void theTimePassesWithoutANewSpeed() {
        watch.motion(new Motion(50, Motion.Choice.NONE), false, now);
        assertEquals(Situation.ALL_ROUND, watch.now(now + 900));
        assertEquals(Situation.FAST, watch.now(now + 1000));
    }

    @Test
    public void standingBecomesParked() {
        assertEquals("a queue", Situation.ALL_ROUND, drive(0, 290));
        assertEquals(Situation.PARKED, drive(0, 12));
        assertEquals(Situation.ALL_ROUND, drive(5, 1));
        assertEquals("from the beginning", Situation.ALL_ROUND, drive(0, 290));
    }

    @Test
    public void reversingComesFirstAndEndsAtOnce() {
        drive(50, 3);
        watch.motion(new Motion(3, Motion.Choice.NONE), true, now);
        assertEquals(Situation.REVERSING, watch.now(now));
        watch.motion(Motion.UNKNOWN, true, now);
        assertEquals(Situation.REVERSING, watch.now(now + 5000));
        watch.motion(new Motion(3, Motion.Choice.NONE), false, now += 5000);
        assertEquals(Situation.ALL_ROUND, watch.now(now));
    }

    /** Nobody knows how fast it is, so every side counts. */
    @Test
    public void withoutASpeedItLooksAllAround() {
        assertEquals(Situation.ALL_ROUND, watch.now(now));
        assertEquals(Situation.FAST, drive(60, 3));
        watch.motion(Motion.UNKNOWN, false, now += 250);
        assertEquals(Situation.ALL_ROUND, watch.now(now));
        assertEquals("the time before does not count", Situation.ALL_ROUND, watch.now(now + 5000));
        assertEquals(Situation.FAST, drive(60, 2));
    }

    @Test
    public void movingOffAfterAStop() {
        drive(10, 3);
        drive(0, 1);
        drive(5, 1);
        assertFalse("too short for a stop", watch.movesOff(now));
        drive(0, 5);
        assertFalse(watch.movesOff(now));
        drive(5, 2);
        assertTrue(watch.movesOff(now));
        drive(5, 2);
        assertFalse(watch.movesOff(now));
    }

    @Test
    public void theSharesOfTheFourSidesAreWhole() {
        for (Situation s : Situation.values()) {
            for (Place side : new Place[]{null, Place.LEFT, Place.RIGHT}) {
                int sum = 0;
                for (Place p : new Place[]{Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT}) sum += s.share(p, side);
                assertEquals(100, sum);
            }
            for (Place p : Place.values()) assertTrue(s.share(p) > 0);
            for (Place p : new Place[]{Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT}) {
                assertTrue("the main one comes first", s.main() == null || p == s.main() || 2 * s.share(p) < s.share(s.main()));
            }
        }
        assertEquals(Place.FRONT, Situation.FAST.main());
        assertEquals(Place.REAR, Situation.REVERSING.main());
        assertNull(Situation.ALL_ROUND.main());
        assertTrue(Situation.REVERSING.share(Place.LEFT, Place.LEFT) > Situation.REVERSING.share(Place.RIGHT, Place.LEFT));
        assertEquals("only while reversing", 19, Situation.FAST.share(Place.LEFT, Place.RIGHT));
    }
}
