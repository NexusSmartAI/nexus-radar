/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

public class SpeedMeterTest {
    private static final int CORES = 8;
    private static final float SHARE = LookPlan.SHARE;
    private SpeedMeter meter = new SpeedMeter(CORES, SHARE, null);
    private long now = 50_000;
    private int changes;

    /** So many looks of this time, each with four threads that all work. */
    private void looks(int count, int ms) {
        looks(count, ms, false);
    }

    private void looks(int count, int ms, boolean strained) {
        for (int i = 0; i < count; i++) {
            if (meter.look(now, now + ms, ms * 4L, 4, strained)) changes++;
            now += ms + 100;
        }
    }

    private void warmUp() {
        looks(1, 100);
        now += SpeedMeter.WARM_UP_MS;
    }

    /** Milliseconds that a look may take for so many looks in a second. */
    private static int msFor(double looks) {
        return (int) Math.round(1000 / looks * CORES * SHARE / 4);
    }

    /** The times that were measured on it: 284 ms in most minutes, 199 ms with another way of running. */
    @Test
    public void theFirstPlayerIsAMiddleOne() {
        for (int ms : new int[]{284, 199}) {
            for (float share : new float[]{0.25f, 0.4f}) {
                meter = new SpeedMeter(CORES, share, null);
                warmUp();
                looks(400, ms);
                assertEquals(ms + " " + share, PlayerSpeed.MIDDLE, meter.speed());
            }
        }
    }

    @Test
    public void theFirstMinutesAndAHotPlayerDoNotCount() {
        assertEquals(PlayerSpeed.MIDDLE, meter.speed());
        assertEquals("", meter.toString());
        looks(100, 1500);
        assertEquals("", meter.toString());
        now += SpeedMeter.WARM_UP_MS;
        looks(500, 1500, true);
        assertEquals("", meter.toString());
        looks(SpeedMeter.LOOKS * SpeedMeter.DOWN, 1500);
        assertEquals(PlayerSpeed.SLOW, meter.speed());
        assertEquals(1, changes);
    }

    @Test
    public void severalResultsMustAgree() {
        warmUp();
        looks(400, msFor(2.5));
        assertEquals(PlayerSpeed.MIDDLE, meter.speed());
        changes = 0;
        for (int i = 0; i < 5; i++) {
            looks(SpeedMeter.LOOKS, msFor(1));
            looks(SpeedMeter.LOOKS, msFor(2.5));
            looks(SpeedMeter.LOOKS * 2, msFor(6));
            looks(SpeedMeter.LOOKS, msFor(2.5));
        }
        assertEquals("one odd minute changes nothing", 0, changes);
        looks(SpeedMeter.LOOKS * SpeedMeter.UP, msFor(6));
        assertEquals(PlayerSpeed.FAST, meter.speed());
        looks(SpeedMeter.LOOKS * SpeedMeter.DOWN, msFor(1));
        assertEquals(PlayerSpeed.SLOW, meter.speed());
    }

    @Test
    public void atALimitItDoesNotGoToAndFro() {
        warmUp();
        looks(200, msFor(2));
        changes = 0;
        for (int i = 0; i < 20; i++) {
            looks(SpeedMeter.LOOKS * 4, msFor(1.42));
            looks(SpeedMeter.LOOKS * 4, msFor(1.58));
        }
        assertEquals(0, changes);
        assertEquals(PlayerSpeed.MIDDLE, meter.speed());
    }

    @Test
    public void isKeptFromStartToStart() {
        warmUp();
        looks(400, msFor(1.1));
        SpeedMeter next = new SpeedMeter(CORES, SHARE, meter.toString());
        assertEquals(PlayerSpeed.SLOW, next.speed());
        assertEquals(1.1f, next.looks(), 0.05f);
        for (String bad : new String[]{null, "", "SLOW", "QUICK,2", "SLOW,x", "SLOW,-1", "SLOW,NaN", "FAST,1,2"}) {
            next = new SpeedMeter(CORES, SHARE, bad);
            assertEquals(bad, PlayerSpeed.MIDDLE, next.speed());
            assertEquals(bad, 0, next.looks(), 0);
        }
    }

    @Test
    public void aSlowPlayerWatchesFewerViewsButNeverNone() {
        assertEquals(2, PlayerSpeed.SLOW.views(1.4f, 4));
        assertEquals(1, PlayerSpeed.SLOW.views(0.7f, 4));
        assertEquals(1, PlayerSpeed.SLOW.views(0.1f, 4));
        assertEquals(1, PlayerSpeed.SLOW.views(1.4f, 1));
        assertEquals(0, PlayerSpeed.SLOW.views(1.4f, 0));
        for (PlayerSpeed s : new PlayerSpeed[]{PlayerSpeed.MIDDLE, PlayerSpeed.FAST}) assertEquals(4, s.views(0, 4));
        assertFalse(PlayerSpeed.SLOW.lines);
    }
}
