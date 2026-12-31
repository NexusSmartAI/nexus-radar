/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.IntToDoubleFunction;

public class WayTrialTest {
    private final Map<String, Integer> times = new HashMap<>();
    private final Map<String, Integer> counted = new HashMap<>();
    private final List<String> opened = new ArrayList<>();
    private int runs;
    /** How much slower everything is at this look. */
    private IntToDoubleFunction busy = i -> 1;
    private WayTrial trial;

    private String fastest(String now, String... broken) {
        trial = new WayTrial(Way.read(now), Way.all(8));
        opened.add(trial.way().toString());
        boolean first = true;
        while (!trial.over() && runs < 400) {
            String w = trial.way().toString();
            boolean other;
            if (Arrays.asList(broken).contains(w)) {
                other = trial.failed();
            } else {
                // The first run is always slow.
                other = trial.ran((int) (times.get(w) * busy.applyAsDouble(runs++)) + (first ? 500 : 0));
                if (!first) counted.merge(w, 1, Integer::sum);
                first = false;
            }
            assertEquals("tells each change", other, !trial.way().toString().equals(w) || Arrays.asList(broken).contains(w));
            if (!other) continue;
            opened.add(trial.way().toString());
            first = true;
        }
        assertTrue(trial.over());
        return trial.best().toString();
    }

    private void takes(int cpu2, int cpu3, int cpu4, int xnn2, int xnn3, int xnn4) {
        times.put("cpu2", cpu2);
        times.put("cpu3", cpu3);
        times.put("cpu4", cpu4);
        times.put("xnnpack2", xnn2);
        times.put("xnnpack3", xnn3);
        times.put("xnnpack4", xnn4);
        times.put("xnnpack2+2", xnn2 * 3 / 2);
    }

    @Test
    public void theFastestWinsAndHasToWinAgain() {
        takes(300, 220, 180, 200, 140, 100);
        assertEquals("xnnpack4", fastest("xnnpack2"));
        assertEquals(100, trial.bestMs());
        assertTrue("" + counted, counted.get("xnnpack4") >= 2 * WayTrial.BLOCK * WayTrial.ROUNDS);
        List<String> end = opened.subList(opened.size() - 5, opened.size());
        assertEquals("[xnnpack4, xnnpack2, xnnpack4, xnnpack2, xnnpack4]", end.toString());
    }

    @Test
    public void aChangeNeedsFifteenLooksOfEachInTurnsAndAClearGain() {
        takes(300, 300, 300, 200, 180, 300);
        assertEquals("10 % is not enough", "xnnpack2", fastest("xnnpack2"));
        assertEquals(15, (int) counted.get("xnnpack3"));
        assertTrue(opened.toString(), opened.toString().contains("xnnpack2, xnnpack3, xnnpack2, xnnpack3, xnnpack2, xnnpack3, xnnpack2"));
        assertEquals("its time is known now", 200, trial.bestMs());
    }

    /** Two ways that are nearly the same: a small gain counts, but only after more turns. */
    @Test
    public void aSmallGainIsEnoughForNearlyTheSameWay() {
        takes(300, 300, 300, 200, 210, 220);
        times.put("xnnpack2+2", 185);
        assertEquals("xnnpack2+2", fastest("xnnpack2"));
        assertEquals(185, trial.bestMs());
        assertEquals("won twice", 2 * WayTrial.BLOCK * WayTrial.NEAR_ROUNDS, (int) counted.get("xnnpack2+2"));
        counted.clear();
        runs = 0;
        times.put("xnnpack2+2", 193);
        assertEquals("too small", "xnnpack2", fastest("xnnpack2"));
        runs = 0;
        times.put("xnnpack3", 160);
        times.put("xnnpack2+2", 148);
        assertEquals("against another way the usual gain", "xnnpack3", fastest("xnnpack2"));
    }

    @Test
    public void theTextOfAWay() {
        for (Way w : Way.all(8)) assertEquals(w, Way.read(w.toString()));
        assertEquals(new Way("xnnpack", 2), Way.read("xnnpack2"));
        assertFalse(Way.read("xnnpack2").equals(Way.read("xnnpack2+2")));
        for (String no : new String[]{"xnnpack2+3", "cpu2+2", "xnnpack2+", "xnnpack22"}) assertNull(no, Way.read(no));
        assertFalse("one core is not enough", Way.all(2).toString().contains("+"));
    }

    @Test
    public void slowWaysAreLeftEarly() {
        takes(500, 500, 500, 100, 500, 500);
        assertEquals("xnnpack2", fastest("xnnpack2"));
        assertTrue(runs + " looks", runs <= (Way.all(8).size() - 1) * 2 * (WayTrial.BLOCK + 1));
    }

    @Test
    public void brokenWaysAreLeftOut() {
        takes(300, 220, 180, 200, 140, 100);
        assertEquals("cpu4", fastest("cpu2", "xnnpack2", "xnnpack3", "xnnpack4"));
    }

    @Test
    public void theBestOneThatDoesNotOpenAgainIsLeft() {
        takes(300, 220, 180, 200, 140, 100);
        WayTrial t = new WayTrial(Way.read("xnnpack2"), Way.all(8));
        for (int i = 0; i <= WayTrial.BLOCK; i++) t.ran(200);
        for (int i = 0; i <= WayTrial.BLOCK; i++) t.ran(100);
        assertEquals("xnnpack2", t.way().toString());
        assertTrue(t.failed());
        assertTrue(t.over());
        assertEquals(Way.SAFE, t.best());
        assertEquals("not known", 0, t.bestMs());
    }

    /** As on the first player: it was busy first and got calmer, and the slower way was measured last. */
    @Test
    public void aPlayerThatGetsCalmerDoesNotChooseTheSlowerWay() {
        takes(320, 270, 270, 199, 210, 215);
        for (int shape = 0; shape < 40; shape++) {
            runs = 0;
            opened.clear();
            int s = shape;
            Random random = new Random(shape);
            // From nearly three times the usual time down to it, at another moment each time, and every look a little different.
            busy = i -> (1 + 1.7 / (1 + Math.exp((i - 5 * s) / 8.0))) * (0.85 + 0.3 * random.nextDouble());
            assertEquals("calm from look " + 5 * s, "xnnpack2", fastest("xnnpack2"));
        }
    }

    @Test
    public void aRestlessPlayerChangesNothing() {
        takes(320, 270, 270, 199, 210, 215);
        int gaveUp = 0;
        for (int period = 1; period <= 60; period++) {
            runs = 0;
            opened.clear();
            int p = period;
            busy = i -> i / p % 2 == 0 ? 1 : 3;
            assertEquals("every " + p, "xnnpack2", fastest("xnnpack2"));
            if (trial.gaveUp()) gaveUp++;
        }
        assertTrue("" + gaveUp, gaveUp > 0);
    }

    @Test
    public void anInterruptedRoundBeginsAgain() {
        WayTrial t = new WayTrial(Way.read("xnnpack2"), Way.all(8));
        for (int i = 0; i <= WayTrial.BLOCK; i++) t.ran(200);
        assertEquals("xnnpack4", t.way().toString());
        t.ran(100);
        t.interrupted();
        assertEquals("xnnpack2", t.way().toString());
        for (int i = 0; i < WayTrial.BLOCK; i++) assertFalse(t.ran(200));
        assertTrue(t.ran(200));
    }
}
