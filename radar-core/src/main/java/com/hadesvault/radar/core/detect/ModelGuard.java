/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * A fault inside a native library ends the whole app, and no Java code can catch it. So a small file is written just
 * before the library is used and removed just after it, see {@link GuardedDetector}. If it is still there, but not from this
 * run, the app was ended in between. Then the detection stays off until the user taps "Try again", and the app cannot end again and again.
 */
public final class ModelGuard {
    private final File mark;
    /** Grows with each trial, because an old detector can be closed after the next one was opened. */
    private int trial;
    private boolean mine;

    public ModelGuard(File mark) {
        this.mark = mark;
    }

    /** Reads the disk. Also true when the player lost its power at just this moment; one tap too many does no harm. */
    public synchronized boolean wasCutOff() {
        return !mine && mark.exists();
    }

    /** Which way was working when the app was ended, see {@link Way}; empty when it cannot be read. */
    synchronized String cutOffIn() {
        byte[] b = new byte[16];
        try (InputStream in = new FileInputStream(mark)) {
            int n = in.read(b);
            return n < 1 ? "" : new String(b, 0, n, StandardCharsets.US_ASCII);
        } catch (IOException e) {
            return "";
        }
    }

    /** Writes the disk. Without the mark there would be no protection, so then the library must not be used. */
    synchronized int begin(String way) throws DetectorException {
        try (FileOutputStream out = new FileOutputStream(mark)) {
            out.write(way.getBytes(StandardCharsets.US_ASCII));
            out.getFD().sync();
            mine = true;
            return ++trial;
        } catch (IOException e) {
            throw new DetectorException("mark", e);
        }
    }

    /** This trial is over and the app still runs. @param of the answer of {@link #begin} */
    synchronized void end(int of) {
        if (of == trial) end();
    }

    /** The user wants to try again. When the file cannot be removed, the detection stays off. */
    public synchronized boolean end() {
        mine = false;
        return mark.delete();
    }
}
