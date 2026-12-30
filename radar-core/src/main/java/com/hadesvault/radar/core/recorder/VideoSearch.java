/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Finds the videos that are written now, whatever their names and folders are: a video counts when it grows. Several can grow
 * at the same time, one for each camera; {@link AnyName#series} keeps them apart. A video without anything in it is never one
 * of them, and one that does not grow is finished. Finished ones are looked at only now and then, so that a stick with a
 * thousand videos costs little. One thread.
 */
final class VideoSearch {
    /**
     * Wanted: only the names of the first player. Its four views are known without asking anybody, so nothing else may be taken
     * for them, for example a film that is just being copied.
     */
    static final String USUAL = "";
    /** Wanted: any video. Only for the set-up, where the user sees the picture before it is used. */
    static final String ANY = "*";
    /** A video that did not grow for so long is finished, or the recorder has a pause. */
    static final long QUIET_MS = 6000;
    /** Finished ones that are asked for their size in one look. */
    private static final int OTHERS = 48;

    private static final class Seen {
        long size;
        /** When it changed last, or was seen first. */
        long changedMs;
    }

    /** A video that has grown since the look before. */
    private static final class Growing {
        final File file;
        final long by;

        Growing(File file, long by) {
            this.file = file;
            this.by = by;
        }
    }

    private final String wanted;
    private Map<String, Seen> all = new HashMap<>();
    /** Folders of the last look. What lies in another one is not new, only not seen before. */
    private Set<String> folders = new HashSet<>();
    private final Map<String, Growing> growing = new TreeMap<>();
    private final Set<String> refused = new HashSet<>();
    /** When a video of each series has grown last. */
    private final Map<String, Long> grew = new TreeMap<>();
    private boolean onlyRefused;
    private File present;
    private File left;
    private boolean unreadable;
    private boolean first;
    private int turn;

    /** @param wanted a value of {@link AnyName#series}, {@link #USUAL} or {@link #ANY} */
    VideoSearch(String wanted) {
        this.wanted = wanted;
    }

    /**
     * @param in  folders to look at
     * @param not the video that is read already, or null; then only the next one of the same camera counts
     * @return the video to read, or null. The first look at a folder finds nothing, because growing needs two.
     */
    File scan(List<File> in, File not, long now) {
        Map<String, Seen> next = new HashMap<>(all.size() + 16);
        Set<String> seen = new HashSet<>();
        growing.clear();
        unreadable = first = false;
        if (not == null) left = null;
        else if (!not.equals(present)) left = present;
        present = not;
        String mine = !wanted.equals(ANY) ? wanted : not == null ? USUAL : AnyName.series(not);
        int number = 0;
        int others = 0;
        for (File folder : in) {
            String[] names = folder.list();
            if (names == null) {
                unreadable |= folder.isDirectory();
                continue;
            }
            seen.add(folder.getPath());
            boolean known = folders.contains(folder.getPath());
            first |= !known;
            for (String name : names) {
                if (wanted.equals(USUAL) ? !AnyName.usual(name) : !VideoKind.named(name)) continue;
                File f = new File(folder, name);
                String path = f.getPath();
                Seen s = known ? all.get(path) : null;
                boolean fresh = s == null;
                number++;
                if (!fresh && now - s.changedMs > QUIET_MS) {
                    // One after the other has its turn. When it has grown, it counts from the next look on.
                    if (number > turn && others < OTHERS) {
                        others++;
                        turn = number;
                        long size = f.length();
                        if (size != s.size) s.changedMs = now;
                        s.size = size;
                    }
                    next.put(path, s);
                    continue;
                }
                long size = f.length();
                long before = fresh ? 0 : s.size;
                if (fresh) s = new Seen();
                if (fresh || size != before) s.changedMs = now;
                s.size = size;
                next.put(path, s);
                if (!known || size <= before) continue;
                if (wanted.equals(ANY)) grew.put(AnyName.series(f), now);
                if (f.equals(not)) continue;
                // The next video begins empty. One that had something in it already, and is older or was read before, is finished.
                if (not != null && !fresh && before > 0
                        && (f.equals(left) || AnyName.compare(name, not.getName()) < 0)) continue;
                String series = AnyName.series(f);
                if (!mine.isEmpty() && !mine.equals(series)) continue;
                Growing old = growing.get(series);
                if (old == null || AnyName.compare(name, old.file.getName()) > 0) {
                    growing.put(series, new Growing(f, size - before));
                }
            }
        }
        if (others < OTHERS) turn = 0;
        grew.values().removeIf(ms -> now - ms > QUIET_MS);
        all = next;
        folders = seen;
        Growing best = null;
        for (Growing g : growing.values()) {
            if (refused.contains(AnyName.series(g.file))) continue;
            if (best == null || better(g, best)) best = g;
        }
        onlyRefused = best == null && !growing.isEmpty();
        return best == null ? null : best.file;
    }

    /** A recorder writes the time into its names. Beside the real video some write a small one of the same picture. */
    private static boolean better(Growing a, Growing b) {
        boolean timed = !AnyName.order(a.file.getName()).isEmpty();
        return timed == AnyName.order(b.file.getName()).isEmpty() ? timed : a.by > b.by;
    }

    /** Radar cannot read such videos, so they do not count any more. Something else can grow beside them. */
    void refuse(File f) {
        refused.add(AnyName.series(f));
    }

    /** In the last look only videos have grown that Radar cannot read. */
    boolean onlyRefused() {
        return onlyRefused;
    }

    /** One series for each video that grows at the same time and can be read; only with {@link #ANY}. */
    List<String> cameras() {
        List<String> out = new ArrayList<>(grew.keySet());
        out.removeAll(refused);
        return out;
    }

    /** After a long gap growth from before it proves nothing, so the next look counts as the first one. */
    void forget() {
        all = new HashMap<>();
        folders = new HashSet<>();
        turn = 0;
    }

    /** The last look saw a folder for the first time, so it cannot tell yet whether a video grows there. */
    boolean firstLook() {
        return first;
    }

    /** A folder is there, but Android does not let it be read. */
    boolean unreadable() {
        return unreadable;
    }

    /** The last look has found wanted videos in this folder or below it, finished ones too. Empty files hold nothing. */
    boolean holds(File top) {
        for (Map.Entry<String, Seen> e : all.entrySet()) {
            File f = new File(e.getKey());
            if (e.getValue().size == 0 || !wanted.equals(USUAL) && !wanted.equals(ANY) && !wanted.equals(AnyName.series(f))) continue;
            for (File p = f.getParentFile(); p != null; p = p.getParentFile()) if (p.equals(top)) return true;
        }
        return false;
    }

    int videos() {
        return all.size();
    }
}
