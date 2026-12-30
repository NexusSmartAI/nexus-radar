/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Rate, heat and memory. */
public class LoadTest {
    private static final long MB = 1 << 20;

    private static int pictures(FrameGate gate, long cost, Strain strain) {
        int n = 0;
        for (long now = 0; now < 10_000; now += 33) {
            if (!gate.due(now)) continue;
            n++;
            gate.finished(now, now + cost, strain);
        }
        return n;
    }

    @Test
    public void dropsPicturesWhenThePlayerIsSlowOrHot() {
        int normal = pictures(new FrameGate(), 5, Strain.NONE);
        assertTrue(normal + "", normal >= 140 && normal <= 210);
        assertTrue(pictures(new FrameGate(), 60, Strain.NONE) < 65);
        assertTrue(pictures(new FrameGate(), 5, Strain.SOME) < 70);
        int least = pictures(new FrameGate(), 900, Strain.HIGH);
        assertTrue("never so slow that it looks frozen: " + least, least >= 20 && least <= 26);
    }

    /** The detector must not be idle because the view that it needs has cost much; heat still counts. */
    @Test
    public void aWantedPictureWaitsOnlyForTheHeat() {
        FrameGate g = new FrameGate();
        g.finished(1000, 1080, Strain.NONE);
        assertFalse(g.due(1100));
        assertFalse(g.due(1100, false));
        assertTrue(g.due(1100, true));
        g.finished(2000, 2080, Strain.HIGH);
        assertFalse(g.due(2000 + Math.min(FrameGate.MAX_PAUSE_MS, Strain.HIGH.pauseMs) - 1, true));
        assertTrue(g.due(2000 + FrameGate.MAX_PAUSE_MS, true));
    }

    @Test
    public void strainRisesAtOnceAndFallsSlowly() {
        Strain.Watch w = new Strain.Watch();
        assertEquals(Strain.NONE, w.update(0, false, 900 * MB, 100 * MB, 0));
        assertEquals("heat", Strain.HIGH, w.update(3, false, 900 * MB, 100 * MB, 5_000));
        assertEquals(Strain.HIGH, w.update(0, false, 900 * MB, 100 * MB, 10_000));
        long calm = 5_000 + Strain.Watch.CALM_MS;
        assertEquals(Strain.SOME, w.update(0, false, 900 * MB, 100 * MB, calm));
        assertEquals(Strain.SOME, w.update(0, false, 900 * MB, 100 * MB, calm + 5_000));
        assertEquals(Strain.NONE, w.update(0, false, 900 * MB, 100 * MB, calm + Strain.Watch.CALM_MS));
    }

    @Test
    public void littleMemory() {
        Strain.Watch w = new Strain.Watch();
        assertEquals(Strain.SOME, w.update(0, false, 140 * MB, 100 * MB, 0));
        assertEquals("a short low is normal", Strain.SOME, w.update(0, true, 90 * MB, 100 * MB, 5_000));
        assertEquals(Strain.HIGH, w.update(0, true, 90 * MB, 100 * MB, 10_000));
        assertEquals(Strain.SOME, new Strain.Watch().update(2, false, 900 * MB, 100 * MB, 0));
    }

    @Test
    public void picksASlowEnoughRate() {
        assertEquals(4, SizePicker.rate(new int[]{30, 30, 7, 10, 10, 15, 15, 15, 5, 30}));
        assertEquals(2, SizePicker.rate(new int[]{30000, 30000, 15000, 20000}));
        assertEquals(-1, SizePicker.rate(new int[]{5, 10}));
        assertEquals(-1, SizePicker.rate(new int[0]));
        assertFalse(new CameraInfo("1", CameraInfo.Side.BACK, 0, false, new int[0], new int[0]).rates == null);
    }
}
