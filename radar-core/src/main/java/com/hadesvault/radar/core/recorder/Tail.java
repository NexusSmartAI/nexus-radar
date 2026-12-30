/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;

/**
 * Reads one video that another app is still writing, and hands its coded pictures over in their order, see
 * {@link TsParser.Units}. It never writes. One thread only.
 */
interface Tail extends Closeable {
    /** Goes to the last key picture. @return false when the file has no known video at its begin yet; then nothing is open */
    boolean open(File f) throws IOException;

    /** Hands over what is new. @return number of bytes, 0 when there is nothing new */
    int read() throws IOException;

    /** Bytes that were written and not read yet; negative when the file became shorter. */
    long behind() throws IOException;

    /** Leaves out what is too old: goes on with the last key picture. @return false when there is no newer one */
    boolean skip() throws IOException;

    /** The newest settings of the video for the decoder, without the first start code; null before the first. */
    byte[] sps();

    /** The other part of the settings; empty when all of them are in {@link #sps}. */
    byte[] pps();

    /** From the settings, or null when they cannot be read. */
    Sps size();

    /** The last file that was opened is a video, but Radar cannot follow it, see {@link #kind}. */
    boolean otherVideo();

    /** Of the last file that was opened. */
    VideoKind kind();

    @Override
    void close();
}
