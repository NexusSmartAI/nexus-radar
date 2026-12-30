/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;

public class WayStoreTest {
    private static final Way FAST = Way.read("xnnpack4");
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();
    private File file;
    private File mark;

    @Before
    public void setUp() {
        file = new File(folder.getRoot(), "ways");
        mark = new File(folder.getRoot(), "mark");
    }

    @Test
    public void keepsTheBestForThisVersionOnly() {
        WayStore s = new WayStore(file, "1 a");
        assertNull(s.best());
        s.best(FAST, 80);
        s.bad(Way.read("cpu4"));
        WayStore next = new WayStore(file, "1 a");
        assertEquals(FAST, next.best());
        assertTrue(next.isBad(Way.read("cpu4")));
        WayStore updated = new WayStore(file, "2 a");
        assertNull(updated.best());
        assertFalse(updated.isBad(Way.read("cpu4")));
    }

    @Test
    public void damagedFilesOnlyCostANewMeasurement() throws Exception {
        for (String text : new String[]{"", "key=k\nbest=rocket9\n", "key=k\nbest=xnnpack4\nms=x\n", "\\u00", "key=k\nbest=xnnpack4\nbad=xnnpack4\n",
                "key=k\nbest=cpu999\n"}) {
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(text.getBytes("US-ASCII"));
            }
            assertNull(text, new WayStore(file, "k").best());
        }
    }

    /** The app ends while the library works: once can be the end of the power, twice is the way. */
    @Test
    public void aWayThatEndsTheAppIsLeft() throws Exception {
        new WayStore(file, "k").best(FAST, 80);
        new ModelGuard(mark).begin(FAST.toString());
        WayStore second = new WayStore(file, "k");
        assertFalse(second.detectionEndedTheApp(new ModelGuard(mark)));
        assertEquals("one more try", FAST, second.best());
        new ModelGuard(mark).begin(FAST.toString());
        WayStore third = new WayStore(file, "k");
        assertFalse("the safe way goes on", third.detectionEndedTheApp(new ModelGuard(mark)));
        assertNull(third.best());
        assertTrue(third.isBad(FAST));
        assertFalse(mark.exists());
    }

    @Test
    public void goodWorkClearsTheSuspicion() throws Exception {
        for (int i = 0; i < 3; i++) {
            new ModelGuard(mark).begin(FAST.toString());
            WayStore s = new WayStore(file, "k");
            assertFalse(s.detectionEndedTheApp(new ModelGuard(mark)));
            assertFalse(s.isBad(FAST));
            s.good(FAST);
        }
    }

    @Test
    public void whenTheSafeWayEndsTheAppTwiceDetectionStaysOff() throws Exception {
        new ModelGuard(mark).begin(Way.SAFE.toString());
        assertFalse("maybe the power", new WayStore(file, "k").detectionEndedTheApp(new ModelGuard(mark)));
        assertFalse(mark.exists());
        new ModelGuard(mark).begin(Way.SAFE.toString());
        for (int start = 0; start < 3; start++) {
            assertTrue(new WayStore(file, "k").detectionEndedTheApp(new ModelGuard(mark)));
            assertTrue(mark.exists());
        }
        assertFalse(new WayStore(file, "k").isBad(Way.SAFE));
        assertFalse("another version gets a new chance", new WayStore(file, "k2").detectionEndedTheApp(new ModelGuard(mark)));
    }

    /** At each engine stop the power can go off in the first pictures. Good work in between clears it. */
    @Test
    public void theSafeWaySurvivesEveryEngineStop() throws Exception {
        for (int i = 0; i < 5; i++) {
            new ModelGuard(mark).begin(Way.SAFE.toString());
            WayStore s = new WayStore(file, "k");
            assertFalse(s.detectionEndedTheApp(new ModelGuard(mark)));
            s.good(Way.SAFE);
        }
    }
}
