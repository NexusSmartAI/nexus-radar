/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Gives each picture back after some others, or has one of the faults that real decoders have. */
class FakeDecoder implements Decoder {
    private final int holds;
    final List<Long> in = new ArrayList<>();
    boolean silent;
    boolean fails;
    boolean closed;
    int most;
    private long out;
    /** What a wait does; the test moves its clock. */
    java.util.function.IntConsumer waits = ms -> { };

    FakeDecoder(int holds) {
        this.holds = holds;
    }

    @Override
    public boolean put(byte[] data, int length, long number, boolean key) throws IOException {
        if (closed) throw new IllegalStateException("closed");
        if (fails) throw new IOException("fault");
        in.add(number);
        most = Math.max(most, (int) (number - out));
        return true;
    }

    @Override
    public long take(int waitMs) {
        long ready = in.isEmpty() ? 0 : in.get(in.size() - 1) - holds;
        if (silent || ready <= out) {
            waits.accept(waitMs);
            return NONE;
        }
        out = ready;
        return out;
    }

    @Override
    public Yuv picture() throws IOException {
        throw new IOException("form of the picture");
    }

    @Override
    public void drop() {
    }

    @Override
    public void close() {
        closed = true;
    }
}
