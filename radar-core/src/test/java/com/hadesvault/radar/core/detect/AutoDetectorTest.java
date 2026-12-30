/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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

    /** Test double: a network that sleeps; XNNPACK with four threads is the fastest. */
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
                Thread.sleep(way.toString().equals("xnnpack4") ? 5 : 30);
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

    private AutoDetector start() throws DetectorException {
        return AutoDetector.open(new ModelGuard(new File(folder.getRoot(), "mark")), store, 8, 64, 32, () -> 0, (w, x, y) -> {
            opened.add(w.toString());
            if (doNotOpen.contains(w.toString())) throw new DetectorException("test");
            return new Fake(w, x, y);
        });
    }

    private static void look(AutoDetector d, int times) throws DetectorException {
        for (int i = 0; i < times; i++) d.detect(null, 1, 1, null);
    }

    @Test
    public void measuresOnceAndRemembers() throws Exception {
        AutoDetector d = start();
        look(d, 3);
        assertEquals("not while the player is busy", "[cpu2]", opened.toString());
        d.calm(true);
        look(d, 40);
        assertEquals("xnnpack4", d.way());
        d.close();
        opened.clear();
        d = start();
        d.calm(true);
        look(d, 10);
        assertEquals("[xnnpack4]", opened.toString());
        d.close();
        assertEquals(0, open);
    }

    @Test
    public void waysThatDoNotWorkAreLeft() throws Exception {
        for (String w : new String[]{"xnnpack4", "xnnpack3", "xnnpack2"}) doNotOpen.add(w);
        AutoDetector d = start();
        d.calm(true);
        look(d, 40);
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
        for (int i = 0; i < 60; i++) {
            d.detect(null, 1, 1, null);
            if (opened.contains("xnnpack3")) doNotOpen.add("xnnpack4");
        }
        assertFalse(d.way().equals("xnnpack4"));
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
