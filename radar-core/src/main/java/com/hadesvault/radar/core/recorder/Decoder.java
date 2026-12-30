/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.io.IOException;

/** Makes pictures from coded ones. Used by one thread. Every fault is an IOException; then only {@link #close} is left. */
interface Decoder {
    long NONE = -1;

    interface Factory {
        /** @param plain only key pictures, with the slow decoder that every Android has */
        Decoder open(Sps size, byte[] sps, byte[] pps, boolean plain) throws IOException;
    }

    /**
     * Hands over one coded picture. Does not wait.
     *
     * @param number grows by one with each picture
     * @return false while there is no room for it
     */
    boolean put(byte[] data, int length, long number, boolean key) throws IOException;

    /**
     * Waits for a picture, but not longer than this. When several are ready, only the newest one counts.
     *
     * @return its number, or NONE
     */
    long take(int waitMs) throws IOException;

    /** The picture of the last {@link #take}, valid until {@link #drop}. Costs time, so ask only for a picture that is used. */
    Yuv picture() throws IOException;

    /** The picture of the last take is not needed any more. */
    void drop() throws IOException;

    void close();
}
