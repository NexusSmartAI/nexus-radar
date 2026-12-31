/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HangWatchTest {
    private final HangWatch watch = new HangWatch();

    @Test
    public void onlyAThreadWithoutASignOfLifeHangs() {
        for (int s = 0; s < 60; s++) assertFalse(watch.hangs(s * 1000, s * 1000, false));
        for (int s = 60; s <= 65; s++) assertFalse(watch.hangs(59_000, s * 1000, false));
        assertTrue(watch.hangs(59_000, 66_000, false));
    }

    /** The time awake stands still in the night; the last sign of life is then hours old, and nothing hangs. */
    @Test
    public void aNightIsNoHang() {
        assertFalse(watch.hangs(10_000, 10_000, false));
        assertFalse(watch.hangs(10_000, 11_000, false));
        assertFalse(watch.hangs(8 * 3_600_000L, 12_000, false));
    }

    /** It has held up a call for 57 seconds, and a new thread would have waited behind the old one. */
    @Test
    public void aBusyStickGetsAMinuteAndTheDriverKnowsIt() {
        assertFalse(watch.hangs(1000, 1000, false));
        for (int ms = 1500; ms <= 61_000; ms += 500) {
            assertFalse(watch.hangs(1000, ms, true));
            assertEquals(ms >= 3500, watch.slow(ms, true));
        }
        assertTrue(watch.hangs(1000, 61_500, true));
        assertFalse("not the stick", watch.slow(61_500, false));
    }

    @Test
    public void afterAStickTheRestIsShort() {
        assertEquals(2000, HangWatch.rest(0, false));
        assertEquals(8000, HangWatch.rest(2, false));
        assertEquals(60_000, HangWatch.rest(30, false));
        for (int i = 0; i <= 5; i++) assertEquals(2000, HangWatch.rest(i, true));
        assertEquals("a dead stick must not collect threads", 60_000, HangWatch.rest(30, true));
    }
}
