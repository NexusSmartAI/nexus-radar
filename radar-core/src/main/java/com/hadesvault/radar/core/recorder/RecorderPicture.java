/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.io.IOException;

/** The newest picture of the recorder, with all four views in it. Valid only during the call that hands it over. */
public final class RecorderPicture {
    private Decoder decoder;
    private Yuv yuv;
    private int width;
    private int height;
    private long takenMs;
    private int waiting;
    private IOException fault;
    private volatile boolean over;

    void set(Decoder decoder, int width, int height, long takenMs, int waiting) {
        this.waiting = waiting;
        this.decoder = decoder;
        this.width = width;
        this.height = height;
        this.takenMs = takenMs;
        yuv = null;
        fault = null;
    }

    void end() {
        decoder = null;
        yuv = null;
    }

    /** Any thread: its recorder is closed. */
    void close() {
        over = true;
    }

    /** The thread that hands it over has hung and came back, and another one does its work now. Nobody may read it any more. */
    public boolean over() {
        return over;
    }

    /** Why the picture could not be read, or null. The one who wanted to see it has only got an ordinary fault. */
    IOException fault() {
        return fault;
    }

    int width() {
        return width;
    }

    int height() {
        return height;
    }

    /** On the clock of the engine. It was not taken later than that. */
    public long takenMs() {
        return takenMs;
    }

    /** So many newer ones are still in the decoder. */
    public int waiting() {
        return waiting;
    }

    /** Only here the picture is taken out of the decoder. */
    Yuv yuv() {
        if (decoder == null) throw new IllegalStateException("picture is over");
        if (yuv != null) return yuv;
        try {
            yuv = decoder.picture();
        } catch (IOException e) {
            fault = e;
            throw new IllegalStateException("picture", e);
        }
        return yuv;
    }
}
