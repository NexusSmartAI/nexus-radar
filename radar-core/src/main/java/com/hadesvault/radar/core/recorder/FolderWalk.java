/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.LongSupplier;

/**
 * Which folders can hold the videos of a recorder: any folder with videos, on any stick, card or inside of the player. The
 * search goes on by a few folders with each call, because the storage is slow and the recorder writes to it meanwhile. It
 * only reads names. One thread.
 */
final class FolderWalk {
    /** Looked at first. Many players use one of these. */
    private static final String[] USUAL = {RecorderLoop.FOLDER, "DCIM", "Movies", "Video", "Videos", "Record", "Recorder", "DVR",
            "CarDVR", "Camera", "Normal"};
    private static final int EACH_CALL = 12, DEPTH = 4, MOST = 600;
    /** A chosen folder can answer slowly, and the pictures wait meanwhile. */
    private static final long LONGEST_MS = 500;
    /** So many folders are looked at all the time; when there are more, the others come in turns. */
    private static final int ALWAYS = 6, IN_TURN = 2;
    /** Growing is only seen by several looks at the same folder. */
    private static final int LOOKS = 4;

    private static final class Step {
        final File folder;
        final int depth;

        Step(File folder, int depth) {
            this.folder = folder;
            this.depth = depth;
        }
    }

    private final ArrayDeque<Step> open = new ArrayDeque<>();
    /** With videos in them, the most likely ones first. */
    private final List<File> found = new ArrayList<>();
    private List<File> tops = Collections.emptyList();
    private boolean again;
    /** All folders were gone through once; what comes later is new, so it is looked at first. */
    private boolean known;
    /** The begin of the wanted series, or "" for any folder. */
    private final String wanted;
    private final Shelf shelf;
    private final LongSupplier clock;
    private int visited;
    private int calls;

    /** @param series only folders in which such videos can lie, see {@link AnyName#series}; "" for all */
    FolderWalk(String series, Shelf shelf, LongSupplier clock) {
        this.shelf = shelf;
        this.clock = clock;
        wanted = series.substring(0, series.lastIndexOf('/') + 1);
    }

    /** The videos come here now, so the next one is expected here too. */
    void prefer(File folder) {
        if (!found.isEmpty() && found.get(0).equals(folder)) return;
        found.remove(folder);
        found.add(0, folder);
    }

    private void found(File folder) {
        if (found.contains(folder) || !shelf.series(new File(folder, "x")).startsWith(wanted)) return;
        if (known) found.add(0, folder);
        else found.add(folder);
    }

    /** The next calls look for folders again, for example because nothing grows in the known ones. */
    void again() {
        again |= open.isEmpty();
    }

    /** All known folders were looked at. */
    boolean done() {
        return open.isEmpty();
    }

    /** @param tops the top folders of all storage that is in now @return folders to look at now */
    List<File> next(List<File> tops) {
        if (again || !tops.equals(this.tops)) begin(tops);
        long end = clock.getAsLong() + LONGEST_MS;
        for (int i = 0; i < EACH_CALL && !open.isEmpty(); i++) {
            visit(open.poll());
            if (clock.getAsLong() > end) break;
        }
        known |= open.isEmpty();
        if (found.size() <= ALWAYS + IN_TURN) return new ArrayList<>(found);
        List<File> out = new ArrayList<>(found.subList(0, ALWAYS));
        int others = found.size() - ALWAYS;
        int turn = calls++ / LOOKS * IN_TURN;
        for (int i = 0; i < IN_TURN; i++) out.add(found.get(ALWAYS + (turn + i) % others));
        return out;
    }

    private void begin(List<File> tops) {
        this.tops = new ArrayList<>(tops);
        again = false;
        open.clear();
        visited = 0;
        found.removeIf(f -> !inside(f, tops));
        for (String name : USUAL) for (File top : tops) open.add(new Step(new File(top, name), DEPTH));
        for (File top : tops) open.add(new Step(top, 0));
    }

    private static boolean inside(File f, List<File> tops) {
        for (File p = f; p != null; p = p.getParentFile()) if (tops.contains(p)) return true;
        return false;
    }

    private void visit(Step s) {
        if (visited++ >= MOST) {
            open.clear();
            return;
        }
        String[] names = shelf.names(s.folder);
        if (names == null) return;
        boolean videos = false;
        List<Step> below = new ArrayList<>();
        for (String name : names) {
            if (VideoKind.named(name)) {
                videos = true;
                continue;
            }
            if (s.depth >= DEPTH || !worth(name)) continue;
            File f = new File(s.folder, name);
            if (shelf.isFolder(f)) below.add(new Step(f, s.depth + 1));
        }
        // The newest day first, when there is a folder for each day.
        below.sort((a, b) -> AnyName.natural(b.folder.getName(), a.folder.getName()));
        open.addAll(below);
        if (videos) found(s.folder);
        // The folder of the first call can be empty still: a video that comes there is seen at once.
        if (!videos && s.depth == DEPTH && names.length == 0 && s.folder.getPath().replace('\\', '/').endsWith(USUAL[0])) {
            found(s.folder);
        }
    }

    /** Most names with an ending are files, and asking the storage for each one would take long. */
    private static boolean worth(String name) {
        if (name.startsWith(".") || name.startsWith("$")) return false;
        String s = name.toLowerCase(Locale.ROOT);
        if (s.equals("android") || s.equals("lost.dir") || s.equals("system volume information")) return false;
        int dot = s.lastIndexOf('.');
        return dot < 0 || s.length() - dot > 5;
    }
}
