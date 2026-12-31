/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.TreeMap;

/** A stick in the memory. Each call to it can be held up. */
final class FakeStick implements Shelf {
    final File root = new File("stick");
    final File camera = new File(root, RecorderLoop.FOLDER);
    /** Runs at the beginning of each call. */
    Runnable before = () -> { };
    private final TreeMap<String, Bytes> videos = new TreeMap<>();

    private static final class Bytes {
        byte[] all = new byte[1 << 16];
        int size;
    }

    void write(String name, byte[] piece) {
        Bytes b = videos.computeIfAbsent(name, n -> new Bytes());
        if (b.size + piece.length > b.all.length) b.all = Arrays.copyOf(b.all, (b.size + piece.length) * 2);
        System.arraycopy(piece, 0, b.all, b.size, piece.length);
        b.size += piece.length;
        // Of the old ones only the names matter.
        if (videos.size() > 3) videos.pollFirstEntry();
    }

    @Override
    public String[] names(File folder) {
        before.run();
        return folder.equals(camera) ? videos.keySet().toArray(new String[0]) : null;
    }

    @Override
    public boolean isFolder(File f) {
        before.run();
        return f.equals(camera);
    }

    @Override
    public long length(File video) {
        before.run();
        Bytes b = videos.get(video.getName());
        return b == null ? 0 : b.size;
    }

    @Override
    public Video open(File video) throws IOException {
        before.run();
        Bytes b = videos.get(video.getName());
        if (b == null) throw new IOException("gone");
        return new Video() {
            private int at;

            @Override
            public int read(byte[] to, int from, int count) {
                before.run();
                int n = Math.min(count, b.size - at);
                if (n <= 0) return -1;
                System.arraycopy(b.all, at, to, from, n);
                at += n;
                return n;
            }

            @Override
            public void seek(long to) {
                at = (int) to;
            }

            @Override
            public long length() {
                before.run();
                return b.size;
            }

            @Override
            public void close() {
            }
        };
    }
}
