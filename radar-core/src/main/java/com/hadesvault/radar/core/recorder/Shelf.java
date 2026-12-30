/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/** Where videos lie, and how they are read. There is no way to write. Thread of the recorder. */
interface Shelf {
    /** The names of all files and folders in it, or null when it cannot be read. */
    String[] names(File folder);

    boolean isFolder(File f);

    /** 0 when it is not known. */
    long length(File video);

    Video open(File video) throws IOException;

    /** An open video that can still grow. */
    interface Video extends Closeable {
        /** @return number of bytes; 0 or less at the present end */
        int read(byte[] to, int at, int count) throws IOException;

        void seek(long at) throws IOException;

        long length() throws IOException;
    }

    /** By their paths. */
    Shelf PLAIN = new Shelf() {
        @Override
        public String[] names(File folder) {
            return folder.list();
        }

        @Override
        public boolean isFolder(File f) {
            return f.isDirectory();
        }

        @Override
        public long length(File video) {
            return video.length();
        }

        @Override
        public Video open(File video) throws IOException {
            RandomAccessFile f = new RandomAccessFile(video, "r");
            return new Video() {
                @Override
                public int read(byte[] to, int at, int count) throws IOException {
                    return f.read(to, at, count);
                }

                @Override
                public void seek(long at) throws IOException {
                    f.seek(at);
                }

                @Override
                public long length() throws IOException {
                    return f.length();
                }

                @Override
                public void close() throws IOException {
                    f.close();
                }
            };
        }
    };
}
