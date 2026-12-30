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
    private IOException fault;

    void set(Decoder decoder, int width, int height, long takenMs) {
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
