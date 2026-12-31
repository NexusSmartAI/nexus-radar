/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.SystemClock;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.DocumentsContract;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The USB sticks and memory cards that are in, and the storage of the player itself. Players name sticks in many ways, so it
 * looks at several places for them. A folder that the owner has chosen himself counts before the same storage by its path. It
 * never asks Android for the own folders of this app on a stick, because Android would create them there, and nothing may be
 * written while the recorder writes. Any thread, except for the chosen folder.
 */
final class Volumes implements RecorderLoop.Sticks {
    static final String STORAGE = "/storage";

    private final Context context;
    /** Android's name of the chosen folder, or null. */
    private final String chosenId;
    private final TreeShelf tree;
    /** The chosen folder can be read by its path too, which costs much less; null while that is not known. Up to Android 10. */
    private Boolean byPath;

    Volumes(Context context) {
        this.context = context;
        Uri folder = FolderAccess.find(context);
        chosenId = folder == null ? null : DocumentsContract.getTreeDocumentId(folder);
        tree = folder == null ? null
                : new TreeShelf(new ChosenDocs(context.getContentResolver(), folder), SystemClock::elapsedRealtime);
    }

    @Override
    public boolean allowed() {
        return tree != null || paths();
    }

    /** Files can be read by their paths. */
    private boolean paths() {
        return VideoAccess.of(context) == VideoAccess.ALL;
    }

    @Override
    public Shelf shelf() {
        return new Shelf() {
            private Shelf of(File f) {
                return tree != null && TreeShelf.owns(f) ? tree : Shelf.PLAIN;
            }

            @Override
            public String[] names(File folder) {
                return of(folder).names(folder);
            }

            @Override
            public boolean isFolder(File f) {
                return of(f).isFolder(f);
            }

            @Override
            public long length(File video) {
                return of(video).length(video);
            }

            @Override
            public Video open(File video) throws IOException {
                return of(video).open(video);
            }

            @Override
            public String series(File video) {
                return of(video).series(video);
            }
        };
    }

    @Override
    public List<File> chosen() {
        if (tree == null) return Collections.emptyList();
        boolean usable = FolderAccess.pathShowsAll(Build.VERSION.SDK_INT) && paths();
        File path = usable ? FolderAccess.path(chosenId, storage()) : null;
        if (path != null && path.isDirectory()) {
            if (byPath == null) byPath = path.list() != null;
            if (byPath) return TreeShelf.below(path, Shelf.PLAIN);
        }
        return tree.folders();
    }

    @Override
    public List<File> roots() {
        Map<String, File> out = new LinkedHashMap<>();
        if (!paths()) return new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 30) known(out);
        File[] all = new File(STORAGE).listFiles();
        if (all != null) for (File f : all) add(out, f);
        try (BufferedReader in = new BufferedReader(new FileReader("/proc/mounts"))) {
            String line;
            while ((line = in.readLine()) != null) {
                String[] part = line.split(" ", 3);
                if (part.length > 1 && part[1].startsWith(STORAGE + "/")) add(out, new File(part[1]));
            }
        } catch (IOException e) {
            // The other way is left.
        }
        // One video must not be found in two ways.
        if (chosenId != null && !chosen().isEmpty()) out.remove(FolderAccess.volume(chosenId));
        return new ArrayList<>(out.values());
    }

    /** Newer Android says itself where a stick lies. */
    private void known(Map<String, File> to) {
        StorageManager m = context.getSystemService(StorageManager.class);
        if (m == null || Build.VERSION.SDK_INT < 30) return;
        for (StorageVolume v : m.getStorageVolumes()) {
            File f = v.getDirectory();
            if (f != null && !v.isPrimary()) add(to, f);
        }
    }

    @Override
    public File inside() {
        boolean chosen = chosenId != null && FolderAccess.INSIDE.equals(FolderAccess.volume(chosenId)) && !chosen().isEmpty();
        return chosen || !paths() ? null : storage();
    }

    @Override
    public long free(File root) {
        long free = root.getUsableSpace();
        // 0 also when it cannot be asked.
        return free > 0 || root.getTotalSpace() > 0 ? free : -1;
    }

    @Override
    public boolean copying() {
        return CopyMark.fresh(new File(context.getFilesDir(), "radar"), System.currentTimeMillis());
    }

    private static File storage() {
        File f = Environment.getExternalStorageDirectory();
        return f != null && Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState()) ? f : null;
    }

    private static void add(Map<String, File> to, File f) {
        String name = f.getName();
        if (!STORAGE.equals(f.getParent()) || name.equals("emulated") || name.equals("self") || name.equals("enc_emulated")
                || to.containsKey(name)) return;
        String state;
        try {
            state = Environment.getExternalStorageState(f);
        } catch (RuntimeException e) {
            state = Environment.MEDIA_UNKNOWN;
        }
        // Not every player tells it for a stick, so unknown is no reason to leave it out.
        boolean there = Environment.MEDIA_MOUNTED.equals(state) || Environment.MEDIA_MOUNTED_READ_ONLY.equals(state)
                || Environment.MEDIA_UNKNOWN.equals(state);
        // The empty folder of a stick that was pulled out can stay behind.
        if (!there || !f.isDirectory()) return;
        String[] inside = f.list();
        if (inside != null && inside.length == 0) return;
        to.put(name, f);
    }
}
