/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import com.hadesvault.radar.core.StatsRecorder;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * All that is asked of a stick goes through here. A stick that is busy can hold up a call for a minute, and nothing helps but
 * to wait: so the one who watches over the thread must know that it waits for the stick, and not for a decoder that hangs. The
 * work of the decoder is never inside of such a call. Thread of the recorder, except for {@link #waits}.
 */
final class StickCalls implements RecorderLoop.Sticks {
    interface Done {
        /** @param tookMs so long the call has lasted, while the player was awake all the time */
        void waited(long tookMs);
    }

    private final RecorderLoop.Sticks sticks;
    private final RecorderLoop.Time time;
    private final Done done;
    private final Shelf shelf;
    private StatsRecorder numbers = new StatsRecorder();
    private volatile boolean waits;
    private long beganMs;
    private long sleptMs;

    StickCalls(RecorderLoop.Sticks sticks, RecorderLoop.Time time, Done done) {
        this.sticks = sticks;
        this.time = time;
        this.done = done;
        shelf = new TimedShelf(sticks.shelf());
    }

    void count(StatsRecorder to) {
        numbers = to;
    }

    /** Any thread: a call has not come back yet. */
    boolean waits() {
        return waits;
    }

    private void begin() {
        beganMs = time.now();
        sleptMs = time.asleep();
        waits = true;
    }

    private long end() {
        long took = time.now() - beganMs;
        // The player has slept meanwhile: that must be seen as a sleep, not as a slow stick.
        if (took <= 0 || time.asleep() - sleptMs > 1000) took = 0;
        else done.waited(took);
        // Last, or the one who watches could take this thread for one that hangs in the decoder before its sign of life has moved.
        waits = false;
        return took;
    }

    @Override
    public boolean allowed() {
        return sticks.allowed();
    }

    @Override
    public List<File> roots() {
        begin();
        try {
            return sticks.roots();
        } finally {
            numbers.scan(end());
        }
    }

    @Override
    public File inside() {
        return sticks.inside();
    }

    @Override
    public List<File> chosen() {
        begin();
        try {
            return sticks.chosen();
        } finally {
            end();
        }
    }

    @Override
    public Shelf shelf() {
        return shelf;
    }

    @Override
    public long free(File root) {
        begin();
        try {
            return sticks.free(root);
        } finally {
            end();
        }
    }

    @Override
    public boolean copying() {
        return sticks.copying();
    }

    private final class TimedShelf implements Shelf {
        private final Shelf shelf;

        TimedShelf(Shelf shelf) {
            this.shelf = shelf;
        }

        @Override
        public String[] names(File folder) {
            begin();
            try {
                return shelf.names(folder);
            } finally {
                numbers.scan(end());
            }
        }

        @Override
        public boolean isFolder(File f) {
            begin();
            try {
                return shelf.isFolder(f);
            } finally {
                end();
            }
        }

        @Override
        public long length(File video) {
            begin();
            try {
                return shelf.length(video);
            } finally {
                end();
            }
        }

        @Override
        public String series(File video) {
            return shelf.series(video);
        }

        @Override
        public Video open(File video) throws IOException {
            begin();
            try {
                return new TimedVideo(shelf.open(video));
            } finally {
                numbers.open(end());
            }
        }
    }

    private final class TimedVideo implements Shelf.Video {
        private final Shelf.Video video;

        TimedVideo(Shelf.Video video) {
            this.video = video;
        }

        @Override
        public int read(byte[] to, int at, int count) throws IOException {
            begin();
            try {
                return video.read(to, at, count);
            } finally {
                numbers.read(end());
            }
        }

        @Override
        public void readAll(byte[] to, int at, int count) throws IOException {
            begin();
            try {
                video.readAll(to, at, count);
            } finally {
                numbers.read(end());
            }
        }

        @Override
        public void seek(long at) throws IOException {
            begin();
            try {
                video.seek(at);
            } finally {
                end();
            }
        }

        @Override
        public long length() throws IOException {
            begin();
            try {
                return video.length();
            } finally {
                end();
            }
        }

        @Override
        public void close() throws IOException {
            begin();
            try {
                video.close();
            } finally {
                end();
            }
        }
    }
}
