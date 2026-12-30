/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class OutageTest {
    private static final long TICK = 250;
    private final Outage o = new Outage();
    private long now = 1_000_000;
    private long picture = Long.MIN_VALUE / 2;
    private int sounds;
    private long soundAt;

    /** @param pictures the recorder writes */
    private void run(long ms, boolean pictures, boolean moving, boolean awake) {
        for (long end = now + ms; now < end; ) {
            now += TICK;
            if (pictures) picture = now;
            if (!o.look(now, picture, moving, awake)) continue;
            sounds++;
            soundAt = now;
        }
    }

    private void drive() {
        o.begin(now, false);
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
        o.begin(now, false);
        run(37_000, false, true, true);
        assertEquals(Outage.State.STARTING, o.state());
        assertTrue(o.early());
        run(10_000, true, true, true);
        assertEquals(0, sounds);
        assertFalse(o.early());
    }

    @Test
    public void aRecorderThatNeverBeginsIsTold() {
        o.begin(now, false);
        run(Outage.START_MS + 500, false, true, true);
        assertEquals(Outage.State.NO_PICTURES, o.state());
        assertEquals(1, sounds);
    }

    @Test
    public void afterATapTheReasonIsNotHidden() {
        o.begin(now, true);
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

    @Test
    public void nothingIsSaidWhileRadarIsStopped() {
        drive();
        o.end();
        run(120_000, false, true, true);
        assertEquals(Outage.State.NONE, o.state());
        assertEquals(0, sounds);
    }
}
