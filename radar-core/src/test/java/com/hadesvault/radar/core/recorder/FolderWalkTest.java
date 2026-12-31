/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class FolderWalkTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();
    private long now;
    private final FolderWalk walk = new FolderWalk("", Shelf.PLAIN, () -> now);
    private File stick;
    private List<File> tops;

    @Before
    public void setUp() throws IOException {
        stick = folder.newFolder("stick");
        tops = Collections.singletonList(stick);
    }

    private File video(String path) throws IOException {
        File f = new File(stick, path);
        f.getParentFile().mkdirs();
        assertTrue(f.createNewFile());
        return f.getParentFile();
    }

    private List<File> all() {
        List<File> out = walk.next(tops);
        for (int i = 0; i < 100 && !walk.done(); i++) out = walk.next(tops);
        assertTrue(walk.done());
        return out;
    }

    @Test
    public void theUsualFolderComesAtOnce() throws IOException {
        File usual = video("DCIM/Camera/a.ts");
        assertEquals(Collections.singletonList(usual), walk.next(tops));
    }

    @Test
    public void anEmptyUsualFolderIsWatchedToo() {
        File usual = new File(stick, RecorderLoop.FOLDER);
        assertTrue(usual.mkdirs());
        assertEquals(Collections.singletonList(usual), all());
    }

    @Test
    public void findsVideosInAnyFolder() throws IOException {
        Set<File> wanted = new HashSet<>(Arrays.asList(video("a.ts"), video("My recorder/front/b.mp4"), video("x/y/z/c.avi")));
        video("Android/data/some.app/d.ts");
        video(".hidden/e.ts");
        video("1/2/3/4/5/too deep.ts");
        video("Pictures/f.jpg");
        assertEquals(wanted, new HashSet<>(all()));
    }

    @Test
    public void aNewFolderIsFoundByTheNextWalk() throws IOException {
        File old = video("DVR/20260101/a.ts");
        assertEquals(Collections.singletonList(old), all());
        File now = video("DVR/20260102/a.ts");
        assertEquals(Collections.singletonList(old), all());
        walk.again();
        assertEquals(new HashSet<>(Arrays.asList(old, now)), new HashSet<>(all()));
    }

    @Test
    public void manyFoldersComeInTurnsAndTheNewestAlways() throws IOException {
        for (int day = 1; day <= 30; day++) video(String.format("DVR/202601%02d/a.ts", day));
        File newest = new File(stick, "DVR/20260130");
        assertTrue(all().contains(newest));
        Set<File> seen = new HashSet<>();
        for (int i = 0; i < 80; i++) {
            List<File> now = walk.next(tops);
            assertTrue(now.size() <= 8);
            assertTrue(now.contains(newest));
            seen.addAll(now);
        }
        assertEquals(30, seen.size());
    }

    @Test
    public void aStickThatIsGoneIsForgotten() throws IOException {
        video("DVR/a.ts");
        assertFalse(all().isEmpty());
        walk.again();
        assertTrue(walk.next(Collections.emptyList()).isEmpty());
    }

    /** A chosen folder is a question to another app each time, and nothing may look like a sleep of the player. */
    @Test
    public void aSlowStorageHoldsUpNothing() {
        int[] asked = {0};
        Shelf slow = new TreeShelf(new TreeShelf.Docs() {
            @Override
            public String top() {
                return "S:";
            }

            @Override
            public boolean children(String folder, Child each) {
                asked[0]++;
                now += 400;
                String name = folder.substring(folder.lastIndexOf('/') + 1);
                if (name.length() < 12) for (int i = 0; i < 9; i++) each.is(folder + "/" + name.length() + i, name.length() + "" + i, true, 0);
                return true;
            }

            @Override
            public Shelf.Video open(String id) {
                return null;
            }
        }, () -> now);
        FolderWalk mine = new FolderWalk("", slow, () -> now);
        List<File> top = Collections.singletonList(new File(TreeShelf.TOP));
        for (int i = 0; i < 50; i++) {
            long before = now;
            int questions = asked[0];
            mine.next(top);
            assertTrue("" + (now - before), now - before <= 2500);
            assertTrue("" + (asked[0] - questions), asked[0] - questions <= 6);
        }
    }

    @Test
    public void onlyFoldersOfTheWantedVideosAndTheirOwnOneFirst() throws IOException {
        for (int i = 10; i < 40; i++) video("Films/" + i + "x/a.mp4");
        for (int day = 1; day <= 20; day++) video(String.format("DVR/202601%02d/a.ts", day));
        FolderWalk mine = new FolderWalk("dvr/#/a", Shelf.PLAIN, () -> now);
        List<File> now = mine.next(tops);
        while (!mine.done()) now = mine.next(tops);
        for (File f : now) assertEquals("DVR", f.getParentFile().getName());
        File old = new File(stick, "DVR/20260101");
        mine.prefer(old);
        for (int i = 0; i < 20; i++) assertEquals(old, mine.next(tops).get(0));
        File today = video("DVR/20260121/a.ts");
        mine.again();
        do now = mine.next(tops); while (!mine.done());
        for (int i = 0; i < 20; i++) assertTrue("the new one always", mine.next(tops).contains(today));
    }
}
