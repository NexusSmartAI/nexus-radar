/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class WayTrialTest {
    private final Map<String, Integer> times = new HashMap<>();
    private final List<String> tried = new ArrayList<>();
    private int runs;

    private String fastest(String... broken) {
        WayTrial t = new WayTrial(Way.SAFE, Way.all(8));
        tried.add(t.way().toString());
        while (!t.over() && runs < 200) {
            String w = t.way().toString();
            boolean bad = java.util.Arrays.asList(broken).contains(w);
            // The first run is always slow.
            boolean other = bad ? t.failed() : t.ran(times.get(w) + (tried.size() == ++runs ? 500 : 0));
            if (other) tried.add(t.way().toString());
        }
        return t.best().toString();
    }

    private void takes(int cpu2, int cpu3, int cpu4, int xnn2, int xnn3, int xnn4) {
        times.put("cpu2", cpu2);
        times.put("cpu3", cpu3);
        times.put("cpu4", cpu4);
        times.put("xnnpack2", xnn2);
        times.put("xnnpack3", xnn3);
        times.put("xnnpack4", xnn4);
    }

    @Test
    public void theFastestWins() {
        takes(300, 220, 180, 200, 140, 100);
        assertEquals("xnnpack4", fastest());
        assertTrue(runs + " looks", runs <= 36);
    }

    @Test
    public void littleGainIsNotWorthMoreThreads() {
        takes(300, 290, 280, 105, 102, 100);
        assertEquals("xnnpack2", fastest());
    }

    @Test
    public void slowWaysAreLeftEarly() {
        takes(100, 500, 500, 500, 500, 500);
        assertEquals("cpu2", fastest());
        assertTrue(runs + " looks", runs <= 6 + 5 * 3);
    }

    @Test
    public void brokenWaysAreLeftOut() {
        takes(300, 220, 180, 200, 140, 100);
        assertEquals("cpu4", fastest("xnnpack2", "xnnpack3", "xnnpack4"));
        assertFalse(tried.isEmpty());
    }
}
