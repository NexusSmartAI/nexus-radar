/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

/** Reads single bits and the numbers of changing length in the settings of a video. */
final class BitReader {
    private final byte[] data;
    private final int end;
    private int at;

    /**
     * Takes out the bytes that only protect the start codes.
     *
     * @param skip bytes of the head, which are not read
     */
    BitReader(byte[] nal, int skip) {
        data = new byte[nal.length];
        int n = 0;
        int zeros = 0;
        for (int i = skip; i < nal.length; i++) {
            if (zeros >= 2 && nal[i] == 3) {
                zeros = 0;
                continue;
            }
            zeros = nal[i] == 0 ? zeros + 1 : 0;
            data[n++] = nal[i];
        }
        end = n * 8;
    }

    int bit() {
        if (at >= end) throw new IllegalStateException("end");
        int v = data[at >> 3] >> 7 - (at & 7) & 1;
        at++;
        return v;
    }

    int bits(int n) {
        int v = 0;
        for (int i = 0; i < n; i++) v = v << 1 | bit();
        return v;
    }

    void skip(int n) {
        for (int i = 0; i < n; i++) bit();
    }

    int number() {
        int zeros = 0;
        while (bit() == 0) if (++zeros > 31) throw new IllegalStateException("number");
        return zeros == 0 ? 0 : (1 << zeros) - 1 + bits(zeros);
    }
}
