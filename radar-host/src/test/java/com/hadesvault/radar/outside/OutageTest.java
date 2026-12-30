/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.Banner;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class OutageTest {
    private final Outage outage = new Outage();
    private long now = 1000;

    /** Four times a second, as Radar does. @return how often it rang */
    private int go(boolean none, boolean told, long ms) {
        int rang = 0;
        for (long end = now + ms; now < end; now += 250) if (outage.rings(none, told, now)) rang++;
        return rang;
    }

    @Test
    public void ringsOnceForEachOutage() {
        assertEquals(0, go(false, false, 20_000));
        assertEquals("a short break", 0, go(true, false, Outage.BREAK_MS));
        assertEquals(1, go(true, false, 1000));
        assertEquals("not again and again", 0, go(true, false, 600_000));
        go(false, false, Outage.OVER_MS + 1000);
        assertEquals("the next one", 1, go(true, false, 60_000));
    }

    @Test
    public void aPictureThatComesAndGoesIsOneFault() {
        int rang = 0;
        for (int i = 0; i < 20; i++) rang += go(true, false, 5000) + go(false, false, 2000);
        assertEquals(1, rang);
    }

    @Test
    public void aRadarThatNeverHadAPictureRingsToo() {
        assertEquals(1, go(true, false, 5000));
    }

    @Test
    public void silentWhenTheDriverKnowsItAlready() {
        assertFalse(outage.rings(true, true, now));
        assertEquals("the alert has rung for it", 0, go(true, false, 60_000));
        go(false, false, Outage.OVER_MS + 1000);
        assertTrue(go(true, false, 10_000) == 1);
    }

    @Test
    public void theReversingViewOfTheCarIsNoFault() {
        assertTrue(Outage.taken(Arrays.asList(Banner.CAMERA_IN_USE, Banner.CAMERA_PAUSED)));
        assertFalse("one of them has a fault of its own", Outage.taken(Arrays.asList(Banner.CAMERA_LOST, Banner.CAMERA_FAILED)));
        assertFalse(Outage.taken(Arrays.asList(Banner.NO_STICK, Banner.NO_STICK)));
        assertFalse(Outage.taken(Collections.emptyList()));
    }
}
