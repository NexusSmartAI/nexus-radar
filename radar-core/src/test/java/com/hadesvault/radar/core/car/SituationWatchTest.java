/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

public class SituationWatchTest {
    private static final Place[] SIDES = {Place.LEFT, Place.RIGHT};
    private final SituationWatch watch = new SituationWatch();
    private long now = 50_000;

    /** So many seconds with this speed, with vehicles close to these sides. */
    private Situation drive(float kmh, int seconds, Place... close) {
        for (int i = 0; i < seconds * 4; i++) {
            now += 250;
            watch.motion(new Motion(kmh, Motion.Choice.NONE), false, now);
            if (i % 4 == 0) for (Place p : close) watch.close(p, now);
        }
        return watch.now(now);
    }

    @Test
    public void aSlowQueueIsHeavyTrafficAndAnEmptyStreetIsNot() {
        assertEquals(Situation.NORMAL, watch.now(now));
        assertEquals(Situation.NORMAL, drive(15, 60));
        assertEquals("one side is a parked row", Situation.NORMAL, drive(15, 60, Place.LEFT));
        assertEquals(Situation.HEAVY_TRAFFIC, drive(15, 2, SIDES));
        // Now and then the detector sees nothing there.
        assertEquals(Situation.HEAVY_TRAFFIC, drive(25, 60));
        assertEquals("not yet", Situation.HEAVY_TRAFFIC, drive(40, 9));
        assertEquals(Situation.NORMAL, drive(40, 2));
        assertEquals("fast between vehicles", Situation.NORMAL, drive(40, 60, SIDES));
        assertEquals("slow for too short a time", Situation.NORMAL, drive(10, 19, SIDES));
        assertEquals(Situation.HEAVY_TRAFFIC, drive(10, 2, SIDES));
    }

    @Test
    public void aShortFastPieceDoesNotEndIt() {
        drive(10, 30, SIDES);
        for (int i = 0; i < 5; i++) {
            assertEquals(Situation.HEAVY_TRAFFIC, drive(35, 8));
            assertEquals(Situation.HEAVY_TRAFFIC, drive(28, 2));
        }
    }

    @Test
    public void standingBecomesParked() {
        assertEquals("a red light", Situation.NORMAL, drive(0, 55));
        assertEquals(Situation.PARKED, drive(0, 10));
        assertEquals(Situation.NORMAL, drive(5, 1));
        drive(10, 30, SIDES);
        assertEquals("a queue stands longer", Situation.HEAVY_TRAFFIC, drive(0, 200, SIDES));
        assertEquals(Situation.PARKED, drive(0, 110, SIDES));
    }

    @Test
    public void reversingComesFirstAndEndsAtOnce() {
        drive(10, 30, SIDES);
        watch.motion(new Motion(3, Motion.Choice.NONE), true, now);
        assertEquals(Situation.REVERSING, watch.now(now));
        watch.motion(Motion.UNKNOWN, true, now);
        assertEquals(Situation.REVERSING, watch.now(now + 5000));
        watch.motion(new Motion(3, Motion.Choice.NONE), false, now += 5000);
        assertEquals(Situation.HEAVY_TRAFFIC, watch.now(now));
    }

    @Test
    public void withoutASpeedItIsANormalRoad() {
        drive(10, 30, SIDES);
        watch.motion(Motion.UNKNOWN, false, now);
        assertEquals("a bridge", Situation.HEAVY_TRAFFIC, watch.now(now + 5000));
        assertEquals(Situation.NORMAL, watch.now(now + 10_000));
        for (int i = 0; i < 100; i++) watch.close(SIDES[i % 2], now += 1000);
        assertEquals(Situation.NORMAL, watch.now(now));
        assertEquals("the time before does not count", Situation.NORMAL, drive(10, 19, SIDES));
        assertEquals(Situation.HEAVY_TRAFFIC, drive(10, 2, SIDES));
    }

    @Test
    public void movingOffIsNoticedOnlyInHeavyTraffic() {
        drive(0, 10);
        drive(5, 1);
        assertFalse(watch.movesOff(now));
        drive(10, 30, SIDES);
        assertFalse(watch.movesOff(now));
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
            assertEquals(100, s.share(Place.FRONT) + s.share(Place.REAR) + s.share(Place.LEFT) + s.share(Place.RIGHT));
            for (Place p : Place.values()) assertTrue(s.share(p) > 0);
        }
    }
}
