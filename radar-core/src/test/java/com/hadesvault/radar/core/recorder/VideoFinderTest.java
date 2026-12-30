/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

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
import java.io.IOException;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

public class VideoFinderTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();
    private final VideoFinder finder = new VideoFinder();
    private List<File> all;

    @Before
    public void setUp() {
        all = Collections.singletonList(folder.getRoot());
    }

    private File write(String name, int bytes) throws IOException {
        File f = new File(folder.getRoot(), name);
        try (FileOutputStream o = new FileOutputStream(f, true)) {
            o.write(new byte[bytes]);
        }
        return f;
    }

    @Test
    public void knowsTheNamesOfTheRecorder() {
        assertTrue(VideoName.fits("N0000024_20260128_061840_3min.ts"));
        assertTrue(VideoName.fits("n0000001_20200101_000000_5min.TS"));
        assertTrue(VideoName.fits("20260128_061840.ts"));
        assertFalse(VideoName.fits("N0000024_20260128_061840_3min.mp4"));
        assertFalse(VideoName.fits("holiday.ts"));
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(VideoName.startMs("N0000024_20260128_061840_3min.ts"));
        assertEquals(28, c.get(Calendar.DAY_OF_MONTH));
        assertEquals(18, c.get(Calendar.MINUTE));
        assertEquals(VideoName.UNKNOWN, VideoName.startMs("x.ts"));
    }

    @Test
    public void onlyGrowingCounts() throws IOException {
        // The clock was wrong before, so the finished one has the later name.
        write("N0000009_20300101_000000_3min.ts", 500);
        File now = write("N0000001_20200101_000000_3min.ts", 100);
        write("other.ts", 5);
        assertNull(finder.scan(all, null));
        assertNull(finder.scan(all, null));
        write(now.getName(), 1);
        write("other.ts", 5);
        assertEquals(now, finder.scan(all, null));
        assertEquals(2, finder.videos());
    }

    @Test
    public void growthFromBeforeTheNightDoesNotCount() throws IOException {
        File f = write("N0000001_20260101_000000_3min.ts", 100);
        finder.scan(all, null);
        write(f.getName(), 100);
        finder.forget();
        assertNull(finder.scan(all, null));
        write(f.getName(), 100);
        assertEquals(f, finder.scan(all, null));
    }

    @Test
    public void emptyOnesAreLeftOutUntilTheyGrow() throws IOException {
        File old = write("N0000001_20260101_000000_3min.ts", 100);
        finder.scan(all, null);
        for (int i = 0; i < 50; i++) write("N00000" + (10 + i) + "_20260101_0000" + (10 + i) + "_3min.ts", 0);
        assertNull(finder.scan(all, old));
        File next = write("N0000030_20260101_000030_3min.ts", 188);
        assertEquals(next, finder.scan(all, old));
    }

    /** A recorder that saves nothing leaves hundreds of them. They are no proof that it can write there. */
    @Test
    public void aFolderWithEmptyFilesHoldsNothing() throws IOException {
        for (int i = 10; i < 60; i++) write("N00000" + i + "_20260101_0000" + i + "_3min.ts", 0);
        finder.scan(all, null);
        assertFalse(finder.holds(all.get(0)));
        write("N0000061_20260101_000100_3min.ts", 188);
        finder.scan(all, null);
        assertTrue(finder.holds(all.get(0)));
    }

    @Test
    public void theCounterCanStartAgain() throws IOException {
        File old = write("N0009999_20260101_000000_3min.ts", 100);
        finder.scan(all, null);
        write(old.getName(), 100);
        File next = write("N0000001_20260101_000300_3min.ts", 100);
        assertEquals(next, finder.scan(all, old));
    }

    /** While a video is read, only one that begins now can be the next one. */
    @Test
    public void theLastPieceOfAFinishedVideoMakesItNotTheNextOne() throws IOException {
        File one = write("N0000001_20260101_000300_3min.ts", 100);
        finder.scan(all, null);
        write(one.getName(), 100);
        assertEquals(one, finder.scan(all, null));
        // The clock of the player was set back, so the next one looks older.
        File two = write("N0000002_20250101_000000_3min.ts", 0);
        assertNull(finder.scan(all, one));
        write(two.getName(), 100);
        assertEquals(two, finder.scan(all, one));
        write(one.getName(), 100);
        assertNull("just left", finder.scan(all, two));
        File three = write("N0000003_20260101_000600_3min.ts", 100);
        assertEquals(three, finder.scan(all, two));
        write(two.getName(), 100);
        write(one.getName(), 100);
        assertNull("older", finder.scan(all, three));
        // When the present one has stopped, whatever grows is read.
        assertNull(finder.scan(all, null));
        write(one.getName(), 100);
        assertEquals(one, finder.scan(all, null));
    }

    @Test
    public void aStickThatComesBackIsNotNew() throws IOException {
        write("N0000001_20260101_000000_3min.ts", 100);
        finder.scan(all, null);
        assertNull(finder.scan(Collections.emptyList(), null));
        assertNull(finder.scan(all, null));
    }
}
