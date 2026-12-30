/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.source.SourceState;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class OutageTest {
    private static final long TICK = 250;
    private final Outage o = new Outage();
    private long now = 1_000_000;
    private long picture = Long.MIN_VALUE / 2;
    private long watched = Long.MIN_VALUE / 2;
    /** The detector works when there is a picture. */
    private boolean looks = true;
    private boolean known;
    private int sounds;
    private long soundAt;

    /** @param pictures the recorder writes */
    private void run(long ms, boolean pictures, boolean moving, boolean awake) {
        for (long end = now + ms; now < end; ) {
            now += TICK;
            if (pictures) picture = now;
            if (pictures && looks) watched = now;
            if (!o.look(now, picture, watched, moving, awake, known)) continue;
            sounds++;
            soundAt = now;
        }
    }

    private void drive() {
        o.begin(now, true);
        run(12_000, false, false, true);
        run(60_000, true, true, true);
        assertEquals(Outage.State.NONE, o.state());
        assertEquals(0, sounds);
    }

    @Test
    public void oneSignAndOneSoundForEachOutage() {
        drive();
        long lost = now;
        run(Outage.LIMIT_MS, false, true, true);
        assertEquals("a stick can be slow", Outage.State.NONE, o.state());
        run(500, false, true, true);
        assertEquals(Outage.State.NO_PICTURES, o.state());
        assertEquals(1, sounds);
        assertTrue("within 4 s", soundAt - lost <= 4000);
        run(114_000, false, true, true);
        assertEquals("not again and again", 1, sounds);
        assertEquals(now - lost, o.lasts(now));
        run(60_000, true, true, true);
        assertEquals(Outage.State.NONE, o.state());
        assertEquals(0, o.lasts(now));
        run(5000, false, true, true);
        assertEquals("the next one", 2, sounds);
    }

    @Test
    public void aStutteringRecorderMakesOneSound() {
        drive();
        for (int i = 0; i < 10; i++) {
            run(5000, false, true, true);
            assertEquals(Outage.State.NO_PICTURES, o.state());
            run(2000, true, true, true);
            assertEquals("the sign goes as soon as a side is seen again", Outage.State.NONE, o.state());
        }
        assertEquals(1, sounds);
    }

    @Test
    public void aNormalStartIsSilent() {
        o.begin(now, true);
        run(37_000, false, true, true);
        assertEquals(Outage.State.STARTING, o.state());
        assertTrue(o.early());
        run(10_000, true, true, true);
        assertEquals(0, sounds);
        assertFalse(o.early());
    }

    @Test
    public void aRecorderThatNeverBeginsIsTold() {
        o.begin(now, true);
        run(Outage.START_MS + 500, false, true, true);
        assertEquals(Outage.State.NO_PICTURES, o.state());
        assertEquals(1, sounds);
    }

    @Test
    public void whenOnlyRadarStartsTheReasonIsNotHidden() {
        o.begin(now, false);
        run(5000, false, true, true);
        assertEquals(Outage.State.STARTING, o.state());
        assertFalse(o.early());
        run(6000, false, true, true);
        assertEquals(Outage.State.NO_PICTURES, o.state());
    }

    /** The recorder ends with the engine, a moment before the player. */
    @Test
    public void theEndOfADriveIsSilent() {
        drive();
        run(3000, true, false, true);
        run(8000, false, false, true);
        assertEquals("the sign may stand there", Outage.State.NO_PICTURES, o.state());
        run(60_000, false, false, false);
        assertEquals(0, sounds);
        now += 40_000_000; // A night.
        run(12_000, false, false, true);
        assertEquals("a new start", Outage.State.STARTING, o.state());
        run(5000, true, true, true);
        assertEquals(0, sounds);
    }

    @Test
    public void aStandingCarIsToldLater() {
        drive();
        run(Outage.STANDING_MS - 1000, false, false, true);
        assertEquals(0, sounds);
        run(2000, false, false, true);
        assertEquals(1, sounds);
    }

    @Test
    public void withTheScreenOffNothingIsToldAndTheNextLookIsAStart() {
        drive();
        run(9000, false, false, false);
        run(5000, false, true, true);
        assertEquals(Outage.State.STARTING, o.state());
        assertEquals(0, sounds);
    }

    /** Its process was ended in the middle of a drive and came back, and the stick is out. */
    @Test
    public void aRadarThatComesBackWhileDrivingSaysSoon() {
        o.begin(now, false);
        run(Outage.RUNS_MS + 500, false, true, true);
        assertFalse(o.early());
        assertEquals(Outage.State.NO_PICTURES, o.state());
        assertEquals(1, sounds);
    }

    /** Many drivers switch the screen off at night. */
    @Test
    public void aDarkScreenWhileDrivingHidesNothing() {
        drive();
        run(60_000, true, true, false);
        run(5000, false, true, false);
        assertEquals(1, sounds);
        run(20_000, false, true, true);
        assertEquals("the screen comes on, which is no start", Outage.State.NO_PICTURES, o.state());
        assertEquals(1, sounds);
        run(30_000, false, false, false);
        run(5000, false, true, false);
        assertEquals("nor is driving on after a red light", Outage.State.NO_PICTURES, o.state());
        assertEquals(1, sounds);
    }

    @Test
    public void picturesThatNobodyLooksAtAreAnOutageToo() {
        drive();
        looks = false;
        long lost = now;
        run(Outage.WATCH_MS, true, true, true);
        assertEquals("some late answers", Outage.State.NONE, o.state());
        run(500, true, true, true);
        assertEquals(Outage.State.NOT_WATCHED, o.state());
        assertEquals(1, sounds);
        assertEquals(now - lost, o.lasts(now));
        run(60_000, false, true, true);
        assertEquals(Outage.State.NO_PICTURES, o.state());
        assertEquals("from then on", now - lost, o.lasts(now));
        run(60_000, true, true, true);
        assertEquals(Outage.State.NOT_WATCHED, o.state());
        assertEquals("it is one outage", 1, sounds);
        looks = true;
        run(60_000, true, true, true);
        assertEquals(Outage.State.NONE, o.state());
        looks = false;
        run(10_000, true, true, true);
        assertEquals(2, sounds);
    }

    @Test
    public void theDetectorMayNeedSomeTimeToBegin() {
        looks = false;
        o.begin(now, true);
        run(12_000, false, false, true);
        run(Outage.FIRST_MS, true, true, true);
        assertEquals(Outage.State.NONE, o.state());
        assertEquals(0, sounds);
        run(500, true, true, true);
        assertEquals("but it never began", Outage.State.NOT_WATCHED, o.state());
        assertEquals(1, sounds);
    }

    @Test
    public void afterTheRecorderIsBackTheDetectorHasItsTime() {
        drive();
        run(60_000, false, true, true);
        looks = false;
        run(4000, true, true, true);
        assertEquals(Outage.State.NONE, o.state());
        looks = true;
        run(10_000, true, true, true);
        assertEquals(1, sounds);
    }

    @Test
    public void nothingIsSaidWhileRadarIsStopped() {
        drive();
        o.end();
        run(120_000, false, true, true);
        assertEquals(Outage.State.NONE, o.state());
        assertEquals(0, sounds);
    }

    @Test
    public void silentWhenTheDriverKnowsItAlready() {
        drive();
        known = true;
        run(Outage.LIMIT_MS + 1000, false, true, true);
        assertEquals("the sign stands there all the same", Outage.State.NO_PICTURES, o.state());
        known = false;
        run(60_000, false, true, true);
        assertEquals("a warning has rung for it", 0, sounds);
        run(Outage.STEADY_MS + 1000, true, true, true);
        run(5000, false, true, true);
        assertEquals("the next one", 1, sounds);
    }

    @Test
    public void theReversingViewOfTheCarIsNoFault() {
        assertTrue(Outage.away(Arrays.asList(SourceState.IN_USE, SourceState.PAUSED)));
        assertTrue("a 360 window that was closed", Outage.away(Collections.singletonList(SourceState.NOT_SHOWN)));
        assertFalse("one of them has a fault of its own", Outage.away(Arrays.asList(SourceState.LOST, SourceState.FAILED)));
        assertFalse(Outage.away(Arrays.asList(SourceState.NO_STICK, SourceState.NOT_RECORDING)));
        assertFalse(Outage.away(Collections.singletonList(SourceState.RUNNING)));
        assertFalse(Outage.away(Collections.emptyList()));
    }
}
