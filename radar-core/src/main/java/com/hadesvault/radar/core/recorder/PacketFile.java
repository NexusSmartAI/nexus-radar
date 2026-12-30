/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/**
 * A transport stream as if its packets had 188 bytes. Cameras write four more before each one; they are left out here, so
 * nobody else has to know them. All places are counted without them.
 */
final class PacketFile implements Closeable {
    private static final int SIZE = TsParser.PACKET, EXTRA = 4;

    private final RandomAccessFile file;
    private final boolean extra;
    private final byte[] raw;
    private long at;

    PacketFile(File f, boolean extra) throws IOException {
        file = new RandomAccessFile(f, "r");
        this.extra = extra;
        raw = extra ? new byte[256 * (SIZE + EXTRA)] : null;
    }

    long length() throws IOException {
        long all = file.length();
        if (!extra) return all;
        return all / (SIZE + EXTRA) * SIZE + Math.max(0, all % (SIZE + EXTRA) - EXTRA);
    }

    void seek(long to) throws IOException {
        at = to;
        if (!extra) file.seek(to);
    }

    /** As in RandomAccessFile; it may give less than wanted. */
    int read(byte[] out, int from, int count) throws IOException {
        if (!extra) return file.read(out, from, count);
        int in = (int) (at % SIZE);
        file.seek(at / SIZE * (SIZE + EXTRA) + EXTRA + in);
        // The first piece begins after its extra bytes, the others with them.
        int wanted = (int) Math.min(raw.length, count + (long) (in + count) / SIZE * EXTRA);
        int n = file.read(raw, 0, wanted);
        int done = 0;
        int i = 0;
        while (i < n && done < count) {
            int piece = Math.min(Math.min(SIZE - in, n - i), count - done);
            System.arraycopy(raw, i, out, from + done, piece);
            done += piece;
            i += piece;
            in += piece;
            if (in < SIZE) continue;
            in = 0;
            i += EXTRA;
        }
        at += done;
        return done;
    }

    @Override
    public void close() throws IOException {
        file.close();
    }
}
