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
    /** A kind that cannot be read is tried again after this time: the file may only have been damaged. */
    static final long REFUSED_MS = 60_000;
    /** So many new videos without anything in them, and the recorder cannot save. One is empty for a moment at its begin. */
    private static final int EMPTY = 5;
    /** Two videos of one series that grow together for so long are from two cameras. A new one overlaps the old one shortly. */
    static final long TOGETHER_MS = 5000;

    private static final class Seen {
        long size;
        /** When it changed last, or was seen first. */
        long changedMs;
        /** The time in which it was seen growing without a long pause. */
        long firstMs;
        long lastMs = Long.MIN_VALUE / 2;

        void grew(long now) {
            if (now - lastMs > QUIET_MS) firstMs = now;
            lastMs = now;
        }

        boolean together(Seen o) {
            return Math.min(lastMs, o.lastMs) - Math.max(firstMs, o.firstMs) >= TOGETHER_MS;
        }
    }

    /** A video that has grown since the look before. */
    private static final class Growing {
        final File file;
        final long by;
        final Seen seen;

        Growing(File file, long by, Seen seen) {
            this.file = file;
            this.by = by;
            this.seen = seen;
        }
    }

    private final String wanted;
    private final Shelf shelf;
    private Map<String, Seen> all = new HashMap<>();
    /** Folders of the last look. What lies in another one is not new, only not seen before. */
    private Set<String> folders = new HashSet<>();
    private final Map<String, Growing> growing = new TreeMap<>();
    /** What cannot be read or not be told apart, and when that was found; see {@link #key}. */
    private final Map<String, Long> refused = new HashMap<>();
    /** When a video of each series has grown last. */
    private final Map<String, Long> grew = new TreeMap<>();
    /** The one of each series that grows, to find a second one beside it. */
    private final Map<String, Seen> leads = new HashMap<>();
    private final Set<String> alike = new HashSet<>();
    private boolean onlyRefused;
    private File present;
    private File left;
    private boolean unreadable;
    private boolean first;
    private int turn;

    /** @param wanted a value of {@link AnyName#series}, {@link #USUAL} or {@link #ANY} */
    VideoSearch(String wanted, Shelf shelf) {
        this.wanted = wanted;
        this.shelf = shelf;
    }

    /**
     * What one recorder writes in one way. With the kind, because the user can switch the recorder to another one. For the first
     * player all is the same recorder.
     */
    private String key(File f) {
        return wanted.equals(USUAL) ? USUAL : shelf.series(f) + "." + VideoKind.ending(f.getName());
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
        refused.values().removeIf(ms -> now - ms >= REFUSED_MS);
        boolean onlyRefused = false;
        boolean usual = wanted.equals(USUAL);
        Seen reading = null;
        String mine = !wanted.equals(ANY) ? wanted : not == null ? USUAL : shelf.series(not);
        int number = 0;
        int others = 0;
        for (File folder : in) {
            String[] names = shelf.names(folder);
            if (names == null) {
                unreadable |= shelf.isFolder(folder);
                continue;
            }
            seen.add(folder.getPath());
            boolean known = folders.contains(folder.getPath());
            first |= !known;
            for (String name : names) {
                if (usual ? !AnyName.usual(name) : !VideoKind.named(name)) continue;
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
                        long size = shelf.length(f);
                        if (size != s.size) s.changedMs = now;
                        s.size = size;
                    }
                    next.put(path, s);
                    continue;
                }
                long size = shelf.length(f);
                long before = fresh ? 0 : s.size;
                if (fresh) s = new Seen();
                if (fresh || size != before) s.changedMs = now;
                s.size = size;
                next.put(path, s);
                if (!known || size <= before) continue;
                String key = key(f);
                if (!usual) {
                    s.grew(now);
                    beside(key, f, s, now);
                    if (wanted.equals(ANY)) grew.put(key, now);
                }
                if (f.equals(not)) {
                    reading = s;
                    continue;
                }
                // It came here with all that is in it: finished, or the present one has got its real name.
                if (!usual && fresh && (not == null || VideoKind.finished(name).equals(VideoKind.finished(not.getName())))) continue;
                // The next video begins empty. One that had something in it already, and is older or was read before, is finished.
                if (not != null && !fresh && before > 0
                        && (f.equals(left) || AnyName.compare(name, not.getName()) < 0)) continue;
                if (!mine.isEmpty() && !mine.equals(shelf.series(f))) continue;
                if (refused.containsKey(key)) {
                    onlyRefused = true;
                    continue;
                }
                Growing old = growing.get(key);
                if (old == null || AnyName.compare(name, old.file.getName()) > 0) growing.put(key, new Growing(f, size - before, s));
            }
        }
        if (others < OTHERS) turn = 0;
        grew.values().removeIf(ms -> now - ms > QUIET_MS);
        all = next;
        folders = seen;
        Growing best = null;
        for (Growing g : growing.values()) {
            // It runs beside the present one, so it is from another camera.
            if (reading != null && reading.together(g.seen)) continue;
            if (best == null || better(g, best)) best = g;
        }
        this.onlyRefused = best == null && onlyRefused;
        return best == null ? null : best.file;
    }

    /** A recorder writes the time into its names. Beside the real video some write a small one of the same picture. */
    private static boolean better(Growing a, Growing b) {
        boolean timed = !AnyName.order(a.file.getName()).isEmpty();
        return timed == AnyName.order(b.file.getName()).isEmpty() ? timed : a.by > b.by;
    }

    /** Two videos of the same series that grow all the time: no name tells from which camera the next one is. */
    private void beside(String key, File f, Seen s, long now) {
        Seen lead = leads.get(key);
        if (lead == null || now - lead.lastMs > QUIET_MS) leads.put(key, s);
        else if (lead != s && lead.together(s)) {
            alike.add(shelf.series(f));
            // Better nothing than the wrong side of the car.
            if (!wanted.equals(ANY)) refused.put(key, now);
        }
    }

    /** Videos of this series come from two cameras at least, and their names do not tell which one is which. */
    boolean alike(String series) {
        return alike.contains(series);
    }

    /** Radar cannot read such videos, so they do not count for a while. Something else can grow beside them. */
    void refuse(File f, long now) {
        refused.put(key(f), now);
    }

    /** In the last look only videos have grown that Radar cannot read. */
    boolean onlyRefused() {
        return onlyRefused;
    }

    /** One series for each video that grows at the same time and can be read; only with {@link #ANY}. */
    List<String> cameras() {
        List<String> out = new ArrayList<>();
        for (String key : grew.keySet()) {
            String series = key.substring(0, key.lastIndexOf('.'));
            if (!refused.containsKey(key) && !out.contains(series)) out.add(series);
        }
        return out;
    }

    /** After a long gap growth from before it proves nothing, so the next look counts as the first one. */
    void forget() {
        all = new HashMap<>();
        folders = new HashSet<>();
        leads.clear();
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
            if (e.getValue().size == 0 || !wanted.equals(USUAL) && !wanted.equals(ANY) && !wanted.equals(shelf.series(f))) continue;
            for (File p = f.getParentFile(); p != null; p = p.getParentFile()) if (p.equals(top)) return true;
        }
        return false;
    }

    /** Of the wanted videos the newest ones are all empty. */
    boolean onlyEmpty() {
        int empty = 0;
        for (Seen s : all.values()) if (s.size == 0) empty++;
        if (empty < EMPTY) return false;
        String full = null;
        for (Map.Entry<String, Seen> e : all.entrySet()) {
            String name = new File(e.getKey()).getName();
            if (e.getValue().size > 0 && (full == null || AnyName.compare(name, full) > 0)) full = name;
        }
        int newer = 0;
        for (Map.Entry<String, Seen> e : all.entrySet()) {
            if (e.getValue().size == 0 && (full == null || AnyName.compare(new File(e.getKey()).getName(), full) > 0)) newer++;
        }
        return newer >= EMPTY;
    }

    int videos() {
        return all.size();
    }
}
