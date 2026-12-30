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
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class VideoSearchTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();
    private final VideoSearch finder = new VideoSearch(VideoSearch.USUAL, Shelf.PLAIN);
    private final VideoSearch any = new VideoSearch(VideoSearch.ANY, Shelf.PLAIN);
    private long now = 1_000_000;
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
    public void onlyGrowingCounts() throws IOException {
        // The clock was wrong before, so the finished one has the later name.
        write("N0000009_20300101_000000_3min.ts", 500);
        File begun = write("N0000001_20200101_000000_3min.ts", 100);
        write("other.ts", 5);
        assertNull(finder.scan(all, null, now += 300));
        assertNull(finder.scan(all, null, now += 300));
        write(begun.getName(), 1);
        write("other.ts", 5);
        assertEquals(begun, finder.scan(all, null, now += 300));
        assertEquals(2, finder.videos());
    }

    @Test
    public void growthFromBeforeTheNightDoesNotCount() throws IOException {
        File f = write("N0000001_20260101_000000_3min.ts", 100);
        finder.scan(all, null, now += 300);
        write(f.getName(), 100);
        finder.forget();
        assertNull(finder.scan(all, null, now += 300));
        write(f.getName(), 100);
        assertEquals(f, finder.scan(all, null, now += 300));
    }

    @Test
    public void emptyOnesAreLeftOutUntilTheyGrow() throws IOException {
        File old = write("N0000001_20260101_000000_3min.ts", 100);
        finder.scan(all, null, now += 300);
        for (int i = 0; i < 50; i++) write("N00000" + (10 + i) + "_20260101_0000" + (10 + i) + "_3min.ts", 0);
        assertNull(finder.scan(all, old, now += 300));
        File next = write("N0000030_20260101_000030_3min.ts", 188);
        assertEquals(next, finder.scan(all, old, now += 300));
    }

    /** A recorder that saves nothing leaves hundreds of them. They are no proof that it can write there. */
    @Test
    public void aFolderWithEmptyFilesHoldsNothing() throws IOException {
        for (int i = 10; i < 60; i++) write("N00000" + i + "_20260101_0000" + i + "_3min.ts", 0);
        finder.scan(all, null, now += 300);
        assertFalse(finder.holds(all.get(0)));
        write("N0000061_20260101_000100_3min.ts", 188);
        finder.scan(all, null, now += 300);
        assertTrue(finder.holds(all.get(0)));
        VideoSearch other = new VideoSearch("dvr/cam/rec_#", Shelf.PLAIN);
        other.scan(all, null, now);
        assertFalse("not its own videos", other.holds(all.get(0)));
    }

    /** Four views that nobody has asked the user about must not be cut out of a film. */
    @Test
    public void theFirstPlayerTakesNothingElse() throws IOException {
        for (String name : new String[]{"REC_0012.ts", "20260101_000000.mp4", "holiday.ts"}) {
            write(name, 100);
            finder.scan(all, null, now += 300);
            write(name, 100);
            assertNull(finder.scan(all, null, now += 300));
        }
    }

    @Test
    public void theCounterCanStartAgain() throws IOException {
        File old = write("N0009999_20260101_000000_3min.ts", 100);
        finder.scan(all, null, now += 300);
        write(old.getName(), 100);
        File next = write("N0000001_20260101_000300_3min.ts", 100);
        assertEquals(next, finder.scan(all, old, now += 300));
    }

    /** While a video is read, only one that begins now can be the next one. */
    @Test
    public void theLastPieceOfAFinishedVideoMakesItNotTheNextOne() throws IOException {
        File one = write("N0000001_20260101_000300_3min.ts", 100);
        finder.scan(all, null, now += 300);
        write(one.getName(), 100);
        assertEquals(one, finder.scan(all, null, now += 300));
        // The clock of the player was set back, so the next one looks older.
        File two = write("N0000002_20250101_000000_3min.ts", 0);
        assertNull(finder.scan(all, one, now += 300));
        write(two.getName(), 100);
        assertEquals(two, finder.scan(all, one, now += 300));
        write(one.getName(), 100);
        assertNull("just left", finder.scan(all, two, now += 300));
        File three = write("N0000003_20260101_000600_3min.ts", 100);
        assertEquals(three, finder.scan(all, two, now += 300));
        write(two.getName(), 100);
        write(one.getName(), 100);
        assertNull("older", finder.scan(all, three, now += 300));
        // When the present one has stopped, whatever grows is read.
        assertNull(finder.scan(all, null, now += 300));
        write(one.getName(), 100);
        assertEquals(one, finder.scan(all, null, now += 300));
    }

    @Test
    public void aStickThatComesBackIsNotNew() throws IOException {
        write("N0000001_20260101_000000_3min.ts", 100);
        finder.scan(all, null, now += 300);
        assertNull(finder.scan(Collections.emptyList(), null, now += 300));
        assertNull(finder.scan(all, null, now += 300));
    }

    @Test
    public void anyNameAndKindCountsWhenItGrows() throws IOException {
        for (String name : new String[]{"REC_0012.mp4", "holiday.ts", "2026-01-28 10-18-40.avi", "ch01.ts.tmp"}) {
            write(name, 100);
            any.scan(all, null, now += 300);
            File f = write(name, 100);
            assertEquals(f, any.scan(all, null, now += 300));
            assertNull(any.scan(all, null, now += 300));
        }
        write("notes.txt", 10);
        any.scan(all, null, now += 300);
        write("notes.txt", 10);
        assertNull(any.scan(all, null, now += 300));
    }

    @Test
    public void oneVideoForEachCameraIsKeptApart() throws IOException {
        String[] names = {"20260101_000000_B.ts", "20260101_000000_F.ts"};
        for (String n : names) write(n, 100);
        any.scan(all, null, now += 300);
        File back = write(names[0], 50);
        File front = write(names[1], 100);
        assertEquals(front, any.scan(all, null, now += 300));
        assertEquals(Arrays.asList(AnyName.series(back), AnyName.series(front)), any.cameras());
        any.scan(all, front, now += 300);
        assertEquals(2, any.cameras().size());
        any.scan(all, front, now += VideoSearch.QUIET_MS);
        assertEquals("finished", 0, any.cameras().size());

        VideoSearch rear = new VideoSearch(AnyName.series(back), Shelf.PLAIN);
        rear.scan(all, null, now);
        write(names[0], 10);
        write(names[1], 100);
        assertEquals(back, rear.scan(all, null, now += 300));
        // The next one of the front begins first; it is not the next one of the rear.
        write("20260101_000300_F.ts", 100);
        assertNull(rear.scan(all, back, now += 300));
        File next = write("20260101_000300_B.ts", 100);
        assertEquals(next, rear.scan(all, back, now += 300));
    }

    @Test
    public void whatCannotBeReadIsLeftOut() throws IOException {
        write("20260101_000000.mp4", 100);
        write("sub_20260101_000000.ts", 100);
        any.scan(all, null, now += 300);
        File film = write("20260101_000000.mp4", 900);
        assertEquals(film, any.scan(all, null, now += 300));
        any.refuse(film, now);
        write(film.getName(), 900);
        assertNull(any.scan(all, null, now += 300));
        assertTrue(any.onlyRefused());
        write(film.getName(), 900);
        File other = write("sub_20260101_000000.ts", 10);
        assertEquals(other, any.scan(all, null, now += 300));
        assertFalse(any.onlyRefused());
    }

    /** A thousand finished videos are asked for their size only now and then, but one of them that goes on is still found. */
    @Test
    public void aFinishedVideoThatGoesOnIsFoundLater() throws IOException {
        for (int i = 0; i < 300; i++) write(String.format("REC_%04d.ts", i), 10);
        any.scan(all, null, now += 300);
        now += VideoSearch.QUIET_MS;
        for (int i = 0; i < 20; i++) assertNull(any.scan(all, null, now += 300));
        File f = null;
        int looks = 0;
        while (f == null && looks++ < 20) {
            write("REC_0123.ts", 10);
            f = any.scan(all, null, now += 300);
        }
        assertEquals("REC_0123.ts", f.getName());
    }

    /** Some recorders give a finished video its real name. It is complete at once, so it does not grow. */
    @Test
    public void aFinishedVideoWithItsRealNameIsNotNew() throws IOException {
        File now1 = write("REC_0001.ts.tmp", 100);
        VideoSearch mine = new VideoSearch(AnyName.series(now1), Shelf.PLAIN);
        mine.scan(all, null, now += 300);
        write(now1.getName(), 100);
        assertEquals(now1, mine.scan(all, null, now += 300));
        assertTrue(now1.renameTo(new File(folder.getRoot(), "REC_0001.ts")));
        assertNull(mine.scan(all, now1, now += 300));
        assertNull("nothing is read now", mine.scan(all, null, now += 300));
        File next = write("REC_0002.ts.tmp", 100);
        assertEquals(next, mine.scan(all, now1, now += 300));
    }

    /** Better no picture than one of the wrong side. A new video that overlaps the old one shortly is no second camera. */
    @Test
    public void twoCamerasWithTheSameNamesAreNotFollowed() throws IOException {
        File a = write("REC_0001.ts", 100);
        File b = write("REC_0002.ts", 100);
        VideoSearch mine = new VideoSearch(AnyName.series(a), Shelf.PLAIN);
        mine.scan(all, null, now += 300);
        for (int i = 0; i < 5; i++) {
            write(a.getName(), 10);
            write(b.getName(), 10);
            assertEquals(b, mine.scan(all, null, now += 300));
        }
        assertFalse(mine.alike(AnyName.series(a)));
        for (int i = 0; i < 20; i++) {
            write(a.getName(), 10);
            write(b.getName(), 10);
            mine.scan(all, null, now += 300);
        }
        assertTrue(mine.alike(AnyName.series(a)));
        write(b.getName(), 10);
        assertNull(mine.scan(all, null, now += 300));
        assertTrue(mine.onlyRefused());
    }
}
