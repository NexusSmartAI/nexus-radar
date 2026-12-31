/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.Test;

/** A chosen folder looks like any other one to the finder, and is not asked too often. */
public class TreeShelfTest {
    private static final String A = "N0000001_20260101_000001_3min.ts", B = "N0000002_20260101_000101_3min.ts";

    private long now = 10_000;
    private long takes;
    private int questions;
    private String opened;
    private boolean out;
    /** ID of a file or folder, which is its path, and its size; -1 for a folder. */
    private final Map<String, Long> files = new LinkedHashMap<>();

    private final TreeShelf shelf = new TreeShelf(new TreeShelf.Docs() {
        @Override
        public String top() {
            return "S:";
        }

        @Override
        public boolean children(String folder, Child each) {
            questions++;
            now += takes;
            if (out || !folder.equals("S:") && !files.containsKey(folder)) return false;
            String before = folder.equals("S:") ? folder : folder + "/";
            for (Map.Entry<String, Long> f : files.entrySet()) {
                if (!f.getKey().startsWith(before)) continue;
                String name = f.getKey().substring(before.length());
                if (!name.contains("/")) each.is(f.getKey(), name, f.getValue() < 0, Math.max(0, f.getValue()));
            }
            return true;
        }

        @Override
        public Shelf.Video open(String id) {
            opened = id;
            return null;
        }
    }, () -> now);

    @Test
    public void findsTheVideosWhicheverFolderWasChosen() throws IOException {
        files.put("S:DCIM", -1L);
        files.put("S:DCIM/Camera", -1L);
        files.put("S:DCIM/Camera/" + A, 500L);
        assertEquals(2, shelf.folders().size());
        File camera = shelf.folders().get(1);
        assertArrayEquals(new String[]{A}, shelf.names(camera));
        assertEquals(500, shelf.length(new File(camera, A)));
        shelf.open(new File(camera, A));
        assertEquals("S:DCIM/Camera/" + A, opened);
        assertTrue(TreeShelf.owns(camera));
        assertFalse(TreeShelf.owns(new File("/storage/chosen")));
    }

    @Test
    public void theFolderItselfCanHoldThem() {
        files.put("S:" + A, 500L);
        assertEquals(1, shelf.folders().size());
        assertArrayEquals(new String[]{A}, shelf.names(shelf.folders().get(0)));
    }

    @Test
    public void aStickThatIsOutHasNoFolder() {
        out = true;
        assertTrue(shelf.folders().isEmpty());
        assertNull(shelf.names(new File(TreeShelf.TOP)));
        out = false;
        now += TreeShelf.MOST_MS;
        assertEquals(1, shelf.folders().size());
    }

    @Test
    public void aSlowStickIsAskedLessOften() {
        File top = new File(TreeShelf.TOP);
        files.put("S:" + A, 1L);
        takes = 200;
        shelf.names(top);
        files.put("S:" + B, 1L);
        now += 799;
        assertEquals(1, shelf.names(top).length);
        assertEquals(1, questions);
        now += 1;
        assertEquals(2, shelf.names(top).length);
        takes = 60_000;
        now += 10_000;
        shelf.names(top);
        now += TreeShelf.MOST_MS;
        int before = questions;
        shelf.names(top);
        assertEquals("never blind for longer", before + 1, questions);
    }

    @Test
    public void theFinderWorksWithIt() {
        files.put("S:" + A, 500_000L);
        VideoSearch finder = new VideoSearch(VideoSearch.USUAL, shelf);
        assertNull("one look proves nothing", finder.scan(shelf.folders(), null, now));
        files.put("S:" + A, 700_000L);
        now += 1000;
        assertEquals(new File(TreeShelf.TOP, A), finder.scan(shelf.folders(), null, now));
        assertTrue(finder.holds(new File(TreeShelf.TOP)));
    }

    /** What was set up by the path is found in a chosen folder too, and the other way round, whichever folder was chosen. */
    @Test
    public void theNameOfTheCameraDoesNotDependOnTheChosenFolder() {
        String real = AnyName.series(new File("/storage/1A2B-3C4D/DVR/front/20260101_000000.ts"));
        assertEquals("dvr/front/@", real);
        for (String[] c : new String[][]{{"1A2B-3C4D:", "/DVR/front"}, {"1A2B-3C4D:DVR", "/front"}, {"1A2B-3C4D:DVR/front", ""},
                {"primary:DVR/front", ""}}) {
            File video = new File(TreeShelf.TOP + c[1], "20260101_000100.ts");
            assertEquals(c[0], real, new TreeShelf(top(c[0]), () -> now).series(video));
        }
        assertEquals("the storage of any user of the player", AnyName.series(new File("/storage/emulated/10/DVR/a.ts")),
                new TreeShelf(top("primary:DVR"), () -> now).series(new File(TreeShelf.TOP, "b.ts")).replace("/b", "/a"));
    }

    private static TreeShelf.Docs top(String id) {
        return new TreeShelf.Docs() {
            @Override
            public String top() {
                return id;
            }

            @Override
            public boolean children(String folder, Child each) {
                return false;
            }

            @Override
            public Shelf.Video open(String video) {
                return null;
            }
        };
    }

    /** The stick itself was chosen, or its first folder; then another stick is as good. */
    @Test
    public void anotherStickHasTheSameVideos() {
        for (String folder : new String[]{"", "DVR"}) {
            File video = new File(TreeShelf.TOP, "20260101_000000_F.ts");
            assertEquals(new TreeShelf(top("1A2B-3C4D:" + folder), () -> now).series(video),
                    new TreeShelf(top("9F00-11AA:" + folder), () -> now).series(video));
        }
    }

    @Test
    public void aFolderIsKnownFromTheListAboveIt() {
        files.put("S:DVR", -1L);
        files.put("S:notes", 5L);
        File top = new File(TreeShelf.TOP);
        assertTrue(shelf.isFolder(top));
        assertTrue(shelf.isFolder(new File(top, "DVR")));
        assertFalse(shelf.isFolder(new File(top, "notes")));
        assertFalse(shelf.isFolder(new File(top, "DCIM/Camera")));
        assertEquals(1, questions);
    }

    @Test
    public void whereAChosenFolderLies() {
        assertEquals(new File("/storage/1A2B-3C4D/DCIM/Camera"), FolderAccess.path("1A2B-3C4D:DCIM/Camera", null));
        assertEquals(new File("/storage/1A2B-3C4D"), FolderAccess.path("1A2B-3C4D:", null));
        assertEquals(new File("/in/DCIM"), FolderAccess.path("primary:DCIM", new File("/in")));
        assertNull(FolderAccess.path("primary:DCIM", null));
        assertEquals("1A2B-3C4D", FolderAccess.volume("1A2B-3C4D:DCIM"));
        // As the owner reads it, to see whether he has chosen the right one.
        assertEquals("1A2B-3C4D/DCIM/Camera", FolderAccess.name("1A2B-3C4D:DCIM/Camera"));
        assertEquals("1A2B-3C4D", FolderAccess.name("1A2B-3C4D:"));
        assertEquals("/Movies", FolderAccess.name("primary:Movies"));
    }

    /** From Android 11 on a list by the path hides a video that Android's index does not know yet. */
    @Test
    public void newerAndroidIsAskedForTheChosenFolderItself() {
        for (int sdk = 26; sdk <= 29; sdk++) assertTrue(FolderAccess.pathShowsAll(sdk));
        for (int sdk = 30; sdk <= 36; sdk++) assertFalse(FolderAccess.pathShowsAll(sdk));
    }
}
