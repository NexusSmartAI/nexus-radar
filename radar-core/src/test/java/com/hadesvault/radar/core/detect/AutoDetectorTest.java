/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class AutoDetectorTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();
    private final List<String> opened = new ArrayList<>();
    private final Set<String> doNotOpen = new HashSet<>();
    private final Set<String> doNotRun = new HashSet<>();
    private int open;
    private WayStore store;

    @Before
    public void setUp() {
        store = new WayStore(new File(folder.getRoot(), "ways"), "k");
    }

    /** Test double: a network that needs the time that the test has set for its way. */
    private final class Fake implements Detector {
        private final Way way;
        private final int width;
        private final int height;

        Fake(Way way, int width, int height) {
            this.way = way;
            this.width = width;
            this.height = height;
            open++;
            assertEquals("only one network in the memory", 1, open);
        }

        @Override
        public int inputWidth() {
            return width;
        }

        @Override
        public int inputHeight() {
            return height;
        }

        @Override
        public int detect(byte[] rgb, int w, int h, Detection[] out) throws DetectorException {
            if (doNotRun.contains(way.toString())) throw new DetectorException("test");
            try {
                Thread.sleep(slow + (way.toString().equals(fastest) ? 4 : 16));
            } catch (InterruptedException e) {
                throw new DetectorException("test");
            }
            return 0;
        }

        @Override
        public void close() {
            open--;
        }
    }

    private String fastest = "xnnpack4";
    private int slow;
    private long now;

    private AutoDetector start() throws DetectorException {
        return AutoDetector.open(new ModelGuard(new File(folder.getRoot(), "mark")), store, 8, 64, 32, () -> now, (w, x, y) -> {
            opened.add(w.toString());
            if (doNotOpen.contains(w.toString())) throw new DetectorException("test");
            return new Fake(w, x, y);
        });
    }

    private static void look(AutoDetector d, int times) throws DetectorException {
        for (int i = 0; i < times; i++) d.detect(null, 1, 1, null);
    }

    /** Until the trial has ended, but not for ever. */
    private void untilMeasured(AutoDetector d) throws DetectorException {
        for (int i = 0; i < 400 && store.best() == null; i++) look(d, 1);
        assertNotNull(store.best());
    }

    @Test
    public void measuresOnceAndRemembers() throws Exception {
        AutoDetector d = start();
        look(d, AutoDetector.RECENT + 1);
        assertEquals("the most likely one, and nothing is tried while the player is busy", "[xnnpack2]", opened.toString());
        d.calm(true);
        untilMeasured(d);
        assertEquals("xnnpack4", d.way());
        assertEquals("xnnpack4", store.best().toString());
        assertTrue("" + store.bestMs(), store.bestMs() >= 4 && store.bestMs() < 14);
        d.close();
        opened.clear();
        d = start();
        d.calm(true);
        look(d, 2 * AutoDetector.RECENT);
        assertEquals("[xnnpack4]", opened.toString());
        d.close();
        assertEquals(0, open);
    }

    @Test
    public void whatIsFastestAlreadyStaysAndItsTimeIsKept() throws Exception {
        fastest = "xnnpack2";
        AutoDetector d = start();
        d.calm(true);
        untilMeasured(d);
        assertEquals("xnnpack2", d.way());
        assertEquals("xnnpack2", store.best().toString());
        assertTrue(store.bestMs() > 0);
        d.close();
    }

    /** Everything is much slower than in the minutes before: the wrong moment to compare anything. */
    @Test
    public void nothingIsTriedWhileThePlayerIsSlow() throws Exception {
        AutoDetector d = start();
        look(d, AutoDetector.RECENT);
        slow = 14;
        look(d, AutoDetector.RECENT);
        d.calm(true);
        look(d, 2 * AutoDetector.RECENT);
        assertEquals("[xnnpack2]", opened.toString());
        slow = 0;
        look(d, AutoDetector.RECENT + 10);
        assertTrue(opened.toString(), opened.size() > 1);
        d.close();
    }

    /** The kept time is compared at the next starts, but a slow phase alone changes nothing. */
    @Test
    public void aWayThatStaysSlowIsMeasuredAgain() throws Exception {
        store.best(Way.read("cpu3"), 4);
        AutoDetector d = start();
        d.calm(true);
        look(d, AutoDetector.RECENT);
        now = AutoDetector.AGAIN_MS - 1000;
        look(d, AutoDetector.RECENT + 1);
        assertEquals("[cpu3]", opened.toString());
        now = AutoDetector.AGAIN_MS + 1000;
        for (int i = 0; i < 400 && store.best().toString().equals("cpu3"); i++) look(d, 1);
        assertEquals("xnnpack4", store.best().toString());
        d.close();
    }

    @Test
    public void reversingStopsTheTrialAndItGoesOnLater() throws Exception {
        AutoDetector d = start();
        d.calm(true);
        look(d, AutoDetector.RECENT + WayTrial.BLOCK + 3);
        assertEquals("[xnnpack2, xnnpack4]", opened.toString());
        d.calm(false);
        look(d, 60);
        assertEquals("no network is opened now", 2, opened.size());
        d.calm(true);
        look(d, 1);
        assertEquals("the round begins again", "[xnnpack2, xnnpack4, xnnpack2]", opened.toString());
        untilMeasured(d);
        assertEquals("xnnpack4", d.way());
        d.close();
    }

    @Test
    public void waysThatDoNotWorkAreLeft() throws Exception {
        for (String w : new String[]{"xnnpack4", "xnnpack3", "xnnpack2"}) doNotOpen.add(w);
        AutoDetector d = start();
        assertEquals("cpu2", d.way());
        d.calm(true);
        untilMeasured(d);
        assertTrue(d.way(), d.way().startsWith("cpu"));
        assertTrue(store.isBad(Way.read("xnnpack2")));
        d.close();
    }

    @Test
    public void aWayThatFailsLaterFallsBackToTheSafeOne() throws Exception {
        store.best(Way.read("xnnpack4"), 5);
        AutoDetector d = start();
        look(d, 1);
        doNotRun.add("xnnpack4");
        assertThrows(DetectorException.class, () -> look(d, 1));
        assertEquals("cpu2", d.way());
        look(d, 1);
        assertTrue(store.isBad(Way.read("xnnpack4")));
        d.close();
    }

    /** The best way opened in the trial, but not again after it. */
    @Test
    public void neverEndsInALoop() throws Exception {
        AutoDetector d = start();
        d.calm(true);
        for (int i = 0; i < 300 && store.best() == null; i++) {
            d.detect(null, 1, 1, null);
            if (opened.contains("xnnpack3")) doNotOpen.add("xnnpack4");
        }
        assertFalse(d.way().equals("xnnpack4"));
        d.close();
    }

    @Test
    public void anotherShapeInTheMiddleOfATrialGoesBackToTheKnownWay() throws Exception {
        AutoDetector d = start();
        d.calm(true);
        look(d, AutoDetector.RECENT + WayTrial.BLOCK + 3);
        assertEquals("xnnpack4", d.way());
        d.shape(96, 64);
        assertEquals("xnnpack2", d.way());
        d.close();
    }

    @Test
    public void anotherShapeKeepsTheWay() throws Exception {
        store.best(Way.read("xnnpack4"), 5);
        AutoDetector d = start();
        d.shape(64, 32);
        assertEquals(1, opened.size());
        d.shape(96, 64);
        assertEquals("[xnnpack4, xnnpack4]", opened.toString());
        assertEquals(96, d.inputWidth());
        assertEquals(64, d.inputHeight());
        d.close();
    }
}
