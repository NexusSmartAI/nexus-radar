/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * The folder that the owner has chosen in Android's own page, for storage that cannot be read by its path. The paths here
 * begin with TOP and are only names inside of Radar. Each list is a question to another app of Android and can take long on a
 * full stick, so it is not asked for again before four times that long has passed. One thread only.
 */
final class TreeShelf implements Shelf {
    static final String TOP = "/chosen";
    /** The owner may have chosen the stick itself, DCIM, or the folder with the videos. */
    private static final String[] BELOW = {"Camera", "DCIM/Camera"};
    static final long LEAST_MS = 250, MOST_MS = 5000;
    private static final int SHARE = 4;
    /** The usual place of the storage inside of a player. Only its form counts here. */
    private static final File PLAYER = new File("/storage/emulated/0");

    /** What Android tells about the chosen folder. */
    interface Docs {
        interface Child {
            void is(String id, String name, boolean folder, long size);
        }

        /** ID of the chosen folder. */
        String top();

        /** @return false when this folder cannot be read now */
        boolean children(String folder, Child each);

        Video open(String id) throws IOException;
    }

    private static final class Listing {
        final Map<String, String> folders = new HashMap<>();
        final Map<String, String> files = new HashMap<>();
        final Map<String, Long> sizes = new HashMap<>();
        boolean there;
        long nextMs;
    }

    private final Docs docs;
    private final LongSupplier clock;
    private final Map<String, Listing> listings = new HashMap<>();

    TreeShelf(Docs docs, LongSupplier clock) {
        this.docs = docs;
        this.clock = clock;
    }

    /** Where videos can lie in it; empty while the stick is out. */
    List<File> folders() {
        return below(new File(TOP), this);
    }

    /** The chosen folder and the usual ones in it, as far as they are there. */
    static List<File> below(File top, Shelf on) {
        List<File> out = new ArrayList<>();
        if (!on.isFolder(top)) return out;
        out.add(top);
        for (String below : BELOW) {
            File f = new File(top, below);
            if (on.isFolder(f)) out.add(f);
        }
        return out;
    }

    @Override
    public String[] names(File folder) {
        Listing l = look(folder);
        if (l == null) return null;
        List<String> all = new ArrayList<>(l.files.keySet());
        all.addAll(l.folders.keySet());
        return all.toArray(new String[0]);
    }

    @Override
    public boolean isFolder(File f) {
        File parent = f.getParentFile();
        if (parent == null || !owns(parent)) return look(f) != null;
        // The list of the folder above tells it already, without one more question.
        Listing l = look(parent);
        return l != null && l.folders.containsKey(f.getName());
    }

    @Override
    public long length(File video) {
        Listing l = listings.get(key(video.getParentFile()));
        Long size = l == null ? null : l.sizes.get(video.getName());
        return size == null ? 0 : size;
    }

    @Override
    public Video open(File video) throws IOException {
        Listing l = listings.get(key(video.getParentFile()));
        String id = l == null ? null : l.files.get(video.getName());
        if (id == null) throw new IOException("not in the chosen folder");
        return docs.open(id);
    }

    /** By the place where the folder really lies, so that a choice stays good when the folder is chosen later or anew. */
    @Override
    public String series(File video) {
        File top = FolderAccess.path(docs.top(), PLAYER);
        String below = key(video).substring(TOP.length());
        return AnyName.series(new File(top, below));
    }

    static boolean owns(File f) {
        String path = key(f);
        return path.equals(TOP) || path.startsWith(TOP + "/");
    }

    private Listing look(File folder) {
        String key = key(folder);
        Listing before = listings.get(key);
        long now = clock.getAsLong();
        if (before != null && now < before.nextMs) return before.there ? before : null;
        String id = id(folder);
        Listing l = new Listing();
        l.there = id != null && docs.children(id, (child, name, isFolder, size) -> {
            if (name == null || child == null) return;
            if (isFolder) {
                l.folders.put(name, child);
            } else {
                l.files.put(name, child);
                l.sizes.put(name, size);
            }
        });
        long end = clock.getAsLong();
        l.nextMs = end + Math.max(LEAST_MS, Math.min(MOST_MS, SHARE * (end - now)));
        listings.put(key, l);
        return l.there ? l : null;
    }

    private String id(File folder) {
        if (key(folder).equals(TOP)) return docs.top();
        File parent = folder.getParentFile();
        if (parent == null || !owns(parent)) return null;
        Listing l = look(parent);
        return l == null ? null : l.folders.get(folder.getName());
    }

    /** The same on every system on which this is tested. */
    private static String key(File f) {
        return f.getPath().replace(File.separatorChar, '/');
    }
}
