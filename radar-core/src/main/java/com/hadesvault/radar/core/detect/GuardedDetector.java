/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

/**
 * A detector that is watched by a {@link ModelGuard} while it is opened and in its first pictures. The mark is on the disk
 * only while the library works. Between two pictures there is none, because a player can lose its power at any time, and a
 * camera that gives no picture must not look like a fault of the library.
 */
public final class GuardedDetector implements Detector {
    /** After so many good pictures the library is trusted. */
    static final int FIRST = 10;

    public interface Opener {
        Detector open() throws DetectorException;
    }

    private final ModelGuard guard;
    private final Detector real;
    /** 0 when the guard is not needed any more. */
    private int left = FIRST;

    private GuardedDetector(ModelGuard guard, Detector real) {
        this.guard = guard;
        this.real = real;
    }

    /** On the worker thread. A fault that Java can catch is not a reason for the guard. */
    public static Detector open(ModelGuard guard, Opener opener) throws DetectorException {
        int trial = guard.begin();
        try {
            return new GuardedDetector(guard, opener.open());
        } finally {
            guard.end(trial);
        }
    }

    @Override
    public int inputWidth() {
        return real.inputWidth();
    }

    @Override
    public int inputHeight() {
        return real.inputHeight();
    }

    @Override
    public boolean keepsShape() {
        return real.keepsShape();
    }

    @Override
    public int detect(byte[] rgb, int width, int height, Detection[] out) throws DetectorException {
        if (left == 0) return real.detect(rgb, width, height, out);
        int trial = guard.begin();
        try {
            int n = real.detect(rgb, width, height, out);
            left--;
            return n;
        } finally {
            guard.end(trial);
        }
    }

    @Override
    public void close() {
        real.close();
    }
}
