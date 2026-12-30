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

/** A new ModelGuard for the same file stands for the next start of the app. */
public class ModelGuardTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();
    private File mark;

    @Before
    public void setUp() {
        mark = new File(folder.getRoot(), "mark");
    }

    private final class Fake implements Detector {
        boolean broken;
        boolean marked;

        @Override
        public int inputWidth() {
            return 32;
        }

        @Override
        public int inputHeight() {
            return 32;
        }

        @Override
        public int detect(byte[] rgb, int width, int height, Detection[] out) throws DetectorException {
            marked = nextStartIsOff();
            if (broken) throw new DetectorException("test");
            return 0;
        }

        @Override
        public void close() {
        }
    }

    private boolean nextStartIsOff() {
        return new ModelGuard(mark).wasCutOff();
    }

    @Test
    public void appThatEndsWhileOpeningLeavesTheMark() throws Exception {
        ModelGuard g = new ModelGuard(mark);
        GuardedDetector.open(g, "cpu2", () -> {
            assertTrue(nextStartIsOff());
            assertFalse("this run goes on", g.wasCutOff());
            return new Fake();
        });
        assertFalse(nextStartIsOff());
    }

    @Test
    public void eachOfTheFirstPicturesIsMarkedOnlyWhileTheLibraryWorks() throws Exception {
        Fake f = new Fake();
        Detector d = GuardedDetector.open(new ModelGuard(mark), "cpu2", () -> f);
        for (int i = 0; i < GuardedDetector.FIRST + 2; i++) {
            d.detect(null, 1, 1, null);
            assertEquals("picture " + i, i < GuardedDetector.FIRST, f.marked);
            assertFalse("between two pictures", nextStartIsOff());
        }
    }

    /** Opened, no camera gives a picture, and then the player loses its power, as at every stop of the car. */
    @Test
    public void powerLossWithoutAnyPictureIsNoReason() throws Exception {
        GuardedDetector.open(new ModelGuard(mark), "cpu2", Fake::new);
        assertFalse(nextStartIsOff());
    }

    @Test
    public void faultsThatJavaCatchesAndStoppingAreNoReason() throws Exception {
        ModelGuard g = new ModelGuard(mark);
        assertThrows(UnsatisfiedLinkError.class, () -> GuardedDetector.open(g, "cpu2", () -> {
            throw new UnsatisfiedLinkError();
        }));
        assertFalse(nextStartIsOff());
        Fake f = new Fake();
        f.broken = true;
        Detector d = GuardedDetector.open(g, "cpu2", () -> f);
        assertThrows(DetectorException.class, () -> d.detect(null, 1, 1, null));
        assertFalse(nextStartIsOff());
        d.close();
        assertFalse(nextStartIsOff());
    }

    @Test
    public void oldDetectorDoesNotEndTheTrialOfTheNext() throws Exception {
        ModelGuard g = new ModelGuard(mark);
        int old = g.begin("xnnpack4");
        int next = g.begin("xnnpack4");
        g.end(old);
        assertTrue(nextStartIsOff());
        g.end(next);
        assertFalse(nextStartIsOff());
    }

    @Test
    public void oneTapTriesAgain() throws Exception {
        new ModelGuard(mark).begin("xnnpack4"); // The app ends here.
        ModelGuard next = new ModelGuard(mark);
        assertTrue(next.wasCutOff());
        assertEquals("xnnpack4", next.cutOffIn());
        next.end();
        assertFalse(next.wasCutOff());
    }

    @Test
    public void withoutTheMarkTheLibraryIsNotUsed() {
        ModelGuard g = new ModelGuard(new File(mark, "no/folder"));
        assertThrows(DetectorException.class, () -> GuardedDetector.open(g, "cpu2", () -> {
            throw new AssertionError("opened");
        }));
    }
}
