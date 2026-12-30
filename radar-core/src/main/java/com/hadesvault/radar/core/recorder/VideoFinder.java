/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.io.File;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds the video that the recorder writes now: the one that grows, or a new one that is not empty any more. The clock of a
 * player jumps and the counter in the names starts again, so names and dates only decide between two of these. While a video is
 * read, the last piece of an older one can still reach the stick: such a video is not the next one. One thread.
 */
final class VideoFinder {
    private final Shelf shelf;
    private Map<String, Long> sizes = new HashMap<>();
    /** Folders of the last look. What lies in another one is not new, only not seen before. */
    private Set<String> folders = new HashSet<>();
    private boolean unreadable;
    private boolean first;
    private int videos;
    /** The video that is read now, and the one that was read before it. */
    private File present;
    private File left;

    VideoFinder() {
        this(Shelf.PLAIN);
    }

    VideoFinder(Shelf shelf) {
        this.shelf = shelf;
    }

    /**
     * @param not the video that is read already, or null
     * @return the video to read, or null. The first look at a folder finds nothing, because growing needs two.
     */
    File scan(List<File> all, File not) {
        Map<String, Long> now = new HashMap<>(sizes.size() + 16);
        Set<String> seen = new HashSet<>();
        File best = null;
        String order = "";
        unreadable = first = false;
        if (not == null) left = null;
        else if (!not.equals(present)) left = present;
        present = not;
        for (File folder : all) {
            String[] names = shelf.names(folder);
            if (names == null) {
                unreadable |= shelf.isFolder(folder);
                continue;
            }
            seen.add(folder.getPath());
            boolean known = folders.contains(folder.getPath());
            first |= !known;
            for (String name : names) {
                if (!VideoName.fits(name)) continue;
                File f = new File(folder, name);
                String path = f.getPath();
                long size = shelf.length(f);
                now.put(path, size);
                Long before = sizes.get(path);
                if (!known || size == 0 || f.equals(not) || before != null && size <= before) continue;
                String at = VideoName.order(name);
                // The next video begins empty. One that had something in it already, and is older or was read before, is finished.
                if (not != null && before != null && before > 0
                        && (f.equals(left) || at.compareTo(VideoName.order(not.getName())) < 0)) continue;
                if (best != null && at.compareTo(order) <= 0) continue;
                best = f;
                order = at;
            }
        }
        sizes = now;
        folders = seen;
        videos = now.size();
        return best;
    }

    /**
     * After a long gap growth from before it proves nothing: what was written then would be shown as new. So the next look
     * counts as the first one.
     */
    void forget() {
        sizes = new HashMap<>();
        folders = new HashSet<>();
    }

    /** The last look saw a folder for the first time, so it cannot tell yet whether a video grows there. */
    boolean firstLook() {
        return first;
    }

    /** A folder is there, but Android does not let it be read. */
    boolean unreadable() {
        return unreadable;
    }

    /** The last look has found videos of the recorder in this folder, finished ones too. Empty files hold nothing. */
    boolean holds(File folder) {
        for (Map.Entry<String, Long> e : sizes.entrySet()) {
            if (e.getValue() > 0 && folder.equals(new File(e.getKey()).getParentFile())) return true;
        }
        return false;
    }

    int videos() {
        return videos;
    }
}
