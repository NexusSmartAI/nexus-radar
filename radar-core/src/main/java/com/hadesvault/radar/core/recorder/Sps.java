/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

/** The size of the video, read from its settings (H.264 sequence parameter set; {@link HevcSps} for H.265). Does not change. */
final class Sps {
    final Codec codec;
    /** Of the coded picture; always whole blocks. */
    final int codedWidth;
    final int codedHeight;
    /** Of the part that is meant to be seen. */
    final int left;
    final int top;
    final int width;
    final int height;
    /** Brightness goes from 0 to 255, not from 16 to 235. */
    final boolean fullRange;
    /** The most pictures that must wait for a later one, or -1: not said. */
    final int reorder;

    Sps(Codec codec, int codedWidth, int codedHeight, int left, int top, int width, int height, boolean fullRange, int reorder) {
        this.codec = codec;
        this.codedWidth = codedWidth;
        this.codedHeight = codedHeight;
        this.left = left;
        this.top = top;
        this.width = width;
        this.height = height;
        this.fullRange = fullRange;
        this.reorder = reorder;
    }

    /** @param nal without start code. @return null when it cannot be read */
    static Sps read(byte[] nal) {
        if (nal == null || nal.length < 5 || (nal[0] & 0x1F) != 7) return null;
        try {
            return new Bits(nal).sps();
        } catch (IndexOutOfBoundsException | IllegalStateException e) {
            return null;
        }
    }

    private static final class Bits {
        private final byte[] data;
        private final int end;
        private int at;

        /** Takes out the bytes that only protect the start codes. */
        Bits(byte[] nal) {
            data = new byte[nal.length];
            int n = 0;
            int zeros = 0;
            for (int i = 1; i < nal.length; i++) {
                if (zeros >= 2 && nal[i] == 3) {
                    zeros = 0;
                    continue;
                }
                zeros = nal[i] == 0 ? zeros + 1 : 0;
                data[n++] = nal[i];
            }
            end = n * 8;
        }

        private int bit() {
            if (at >= end) throw new IllegalStateException("end");
            int v = data[at >> 3] >> 7 - (at & 7) & 1;
            at++;
            return v;
        }

        private int bits(int n) {
            int v = 0;
            for (int i = 0; i < n; i++) v = v << 1 | bit();
            return v;
        }

        private int number() {
            int zeros = 0;
            while (bit() == 0) if (++zeros > 31) throw new IllegalStateException("number");
            return zeros == 0 ? 0 : (1 << zeros) - 1 + bits(zeros);
        }

        private int signed() {
            int v = number();
            return (v & 1) != 0 ? (v + 1) / 2 : -(v / 2);
        }

        private void scaling(int size) {
            int next = 8;
            int last = 8;
            for (int i = 0; i < size; i++) {
                if (next != 0) next = last + signed() + 256 & 0xFF;
                if (next != 0) last = next;
            }
        }

        Sps sps() {
            int profile = bits(8);
            bits(16);
            number();
            int chroma = 1;
            if (profile == 100 || profile == 110 || profile == 122 || profile == 244 || profile == 44 || profile == 83
                    || profile == 86 || profile == 118 || profile == 128) {
                chroma = number();
                if (chroma == 3) bit();
                number();
                number();
                bit();
                if (bit() != 0) {
                    for (int i = 0; i < (chroma == 3 ? 12 : 8); i++) if (bit() != 0) scaling(i < 6 ? 16 : 64);
                }
            }
            if (chroma != 1) return null; // Only 4:2:0 is read here.
            number();
            int order = number();
            if (order == 0) {
                number();
            } else if (order == 1) {
                bit();
                signed();
                signed();
                for (int n = number(); n > 0; n--) signed();
            }
            number();
            bit();
            int w = (number() + 1) * 16;
            int h = (number() + 1) * 16;
            int whole = bit();
            if (whole == 0) {
                h *= 2;
                bit();
            }
            bit();
            int l = 0, r = 0, t = 0, b = 0;
            if (bit() != 0) {
                l = number() * 2;
                r = number() * 2;
                t = number() * (whole != 0 ? 2 : 4);
                b = number() * (whole != 0 ? 2 : 4);
            }
            if (w > 8192 || h > 8192 || l + r >= w || t + b >= h) return null;
            boolean full = false;
            int reorder = order == 2 ? 0 : -1;
            if (bit() != 0) {
                try {
                    if (bit() != 0 && bits(8) == 255) bits(32);
                    if (bit() != 0) bit();
                    if (bit() != 0) {
                        bits(3);
                        full = bit() != 0;
                        if (bit() != 0) bits(24);
                    }
                    if (bit() != 0) {
                        number();
                        number();
                    }
                    if (bit() != 0) bits(65);
                    boolean hrd = rates();
                    hrd |= rates();
                    if (hrd) bit();
                    bit();
                    if (bit() != 0) {
                        bit();
                        for (int i = 0; i < 4; i++) number();
                        reorder = number();
                    }
                } catch (IllegalStateException e) {
                    // The size is known; the rest is only a help.
                }
            }
            return new Sps(Codec.H264, w, h, l, t, w - l - r, h - t - b, full, reorder);
        }

        private boolean rates() {
            if (bit() == 0) return false;
            int n = number() + 1;
            bits(8);
            for (int i = 0; i < n; i++) {
                number();
                number();
                bit();
            }
            bits(20);
            return true;
        }
    }
}
