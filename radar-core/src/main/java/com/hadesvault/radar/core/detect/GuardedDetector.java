/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import java.util.function.LongSupplier;

/**
 * A detector that is watched by a {@link ModelGuard} while it is opened and in its first pictures. The mark is on the disk
 * only while the library works. Between two pictures there is none, because a player can lose its power at any time, and a
 * camera that gives no picture must not look like a fault of the library.
 */
public final class GuardedDetector implements Detector {
    /** After so many good pictures the library is trusted. */
    static final int FIRST = 10;

    interface Opener {
        Detector open() throws DetectorException;
    }

    private final ModelGuard guard;
    private final Detector real;
    private final String way;
    private final LongSupplier nanos;
    /** 0 when the guard is not needed any more. */
    private int left = FIRST;
    private int runMs;

    private GuardedDetector(ModelGuard guard, String way, Detector real, LongSupplier nanos) {
        this.guard = guard;
        this.way = way;
        this.real = real;
        this.nanos = nanos;
    }

    /** On the worker thread. A fault that Java can catch is not a reason for the guard. */
    static GuardedDetector open(ModelGuard guard, String way, Opener opener) throws DetectorException {
        return open(guard, way, opener, System::nanoTime);
    }

    static GuardedDetector open(ModelGuard guard, String way, Opener opener, LongSupplier nanos) throws DetectorException {
        int trial = guard.begin(way);
        try {
            return new GuardedDetector(guard, way, opener.open(), nanos);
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
    public String way() {
        return way;
    }

    @Override
    public int threads() {
        return real.threads();
    }

    @Override
    public boolean keepsShape() {
        return real.keepsShape();
    }

    @Override
    public int detect(byte[] rgb, int width, int height, Detection[] out) throws DetectorException {
        if (left == 0) return run(rgb, width, height, out);
        int trial = guard.begin(way);
        try {
            int n = run(rgb, width, height, out);
            left--;
            return n;
        } finally {
            guard.end(trial);
        }
    }

    private int run(byte[] rgb, int width, int height, Detection[] out) throws DetectorException {
        long start = nanos.getAsLong();
        int n = real.detect(rgb, width, height, out);
        runMs = (int) ((nanos.getAsLong() - start) / 1_000_000);
        return n;
    }

    boolean trusted() {
        return left == 0;
    }

    /** Time of the last picture, without writing the mark. */
    int runMs() {
        return runMs;
    }

    @Override
    public void close() {
        real.close();
    }
}
