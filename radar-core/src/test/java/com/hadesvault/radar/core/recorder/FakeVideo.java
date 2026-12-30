/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.io.ByteArrayOutputStream;
import java.util.Random;

/** Makes a transport stream in the way of the first recorder: tables once, then coded pictures. The pictures are only noise. */
final class FakeVideo {
    static final int VIDEO = 0x1e1, TABLE = 0x1e0;

    final ByteArrayOutputStream out = new ByteArrayOutputStream();
    /** Writes pictures without their length, as for big ones. */
    boolean noLength;
    /** As H.265 and not H.264. */
    boolean newer;
    /** Fills up the first packet of a picture and not the last one. */
    boolean paddingFirst;
    private final Random random = new Random(7);
    private int counter;

    static byte[] sps(int width, int height) {
        Bits b = new Bits();
        b.bits(66, 8).bits(0, 8).bits(41, 8).ue(0).ue(0).ue(2).ue(1).bits(0, 1);
        int w = (width + 15) / 16;
        int h = (height + 15) / 16;
        b.ue(w - 1).ue(h - 1).bits(1, 1).bits(1, 1);
        int right = w * 16 - width;
        int bottom = h * 16 - height;
        b.bits(right + bottom > 0 ? 1 : 0, 1);
        if (right + bottom > 0) b.ue(0).ue(right / 2).ue(0).ue(bottom / 2);
        // Said about the video: full range not used; no picture waits for a later one.
        b.bits(1, 1).bits(0, 1).bits(0, 1).bits(1, 1).bits(5, 3).bits(0, 1).bits(0, 1).bits(0, 1).bits(0, 1).bits(0, 1)
                .bits(0, 1).bits(0, 1).bits(1, 1).bits(1, 1).ue(0).ue(0).ue(16).ue(16).ue(0).ue(2).bits(1, 1);
        return b.nal(0x67);
    }

    static final byte[] PPS = {0x68, (byte) 0xCA, 0x43, (byte) 0xC8};

    static final byte[] VPS265 = {0x40, 1, 0x0C, 1, (byte) 0xFF, (byte) 0xFF, 1, 0x60}, PPS265 = {0x44, 1, (byte) 0xC1, 0x72, (byte) 0xB4};

    static byte[] sps265(int width, int height) {
        Bits b = new Bits();
        // The second byte of the head, then one layer of time, and the profile and level.
        b.bits(1, 8).bits(0, 4).bits(0, 3).bits(1, 1).bits(0x01, 8).bits(0x60000000, 32).bits(0x9000, 16).bits(0, 32).bits(120, 8);
        int w = (width + 7) / 8 * 8;
        int h = (height + 7) / 8 * 8;
        b.ue(0).ue(1).ue(w).ue(h).bits(w + h > width + height ? 1 : 0, 1);
        if (w + h > width + height) b.ue(0).ue((w - width) / 2).ue(0).ue((h - height) / 2);
        b.ue(0).ue(0).ue(4).bits(1, 1).ue(4).ue(0).ue(0);
        return b.ue(0).ue(3).ue(0).ue(2).ue(0).ue(0).bits(1, 1).nal(0x42);
    }

    static final class Bits {
        private final StringBuilder s = new StringBuilder();

        Bits bits(int v, int n) {
            for (int i = n - 1; i >= 0; i--) s.append(v >> i & 1);
            return this;
        }

        Bits ue(int v) {
            int n = 32 - Integer.numberOfLeadingZeros(v + 1);
            return bits(0, n - 1).bits(v + 1, n);
        }

        byte[] nal(int head) {
            while (s.length() % 8 != 0) s.append('0');
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            o.write(head);
            int zeros = 0;
            for (int i = 0; i < s.length(); i += 8) {
                int v = Integer.parseInt(s.substring(i, i + 8), 2);
                if (zeros == 2 && v <= 3) {
                    o.write(3);
                    zeros = 0;
                }
                zeros = v == 0 ? zeros + 1 : 0;
                o.write(v);
            }
            return o.toByteArray();
        }
    }

    FakeVideo tables() {
        return tables(newer ? 0x24 : 0x1b);
    }

    FakeVideo tables(int type) {
        table(0, new int[]{0, 0, 0xB0, 0x0D, 0, 0, 0xC3, 0, 0, 0, 1, 0xE0 | TABLE >> 8, TABLE & 0xFF, 1, 2, 3, 4});
        table(TABLE, new int[]{0, 2, 0xB0, 0x12, 0, 1, 0xC3, 0, 0, 0xE0 | VIDEO >> 8, VIDEO & 0xFF, 0xF0, 0, type,
                0xE0 | VIDEO >> 8, VIDEO & 0xFF, 0xF0, 0, 1, 2, 3, 4});
        return this;
    }

    private void table(int pid, int[] body) {
        byte[] p = new byte[TsParser.PACKET];
        java.util.Arrays.fill(p, (byte) 0xFF);
        p[0] = 0x47;
        p[1] = (byte) (0x40 | pid >> 8);
        p[2] = (byte) pid;
        p[3] = 0x10;
        for (int i = 0; i < body.length; i++) p[4 + i] = (byte) body[i];
        out.write(p, 0, p.length);
    }

    FakeVideo settings(int width, int height, long pts) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        put(o, newer ? new byte[]{0x46, 1, 0x50} : new byte[]{9, (byte) 0xF0});
        if (newer) put(o, VPS265);
        put(o, newer ? sps265(width, height) : sps(width, height));
        put(o, newer ? PPS265 : PPS);
        pes(o.toByteArray(), pts, false);
        return this;
    }

    /** @return the coded picture, as it must come out again */
    byte[] picture(boolean key, long pts, int size) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        if (!key) put(o, newer ? new byte[]{0x46, 1, 0x50} : new byte[]{9, (byte) 0xF0});
        byte[] body = new byte[size];
        for (int i = 0; i < size; i++) body[i] = (byte) (1 + random.nextInt(255)); // No zero, so no start code.
        body[0] = (byte) (newer ? key ? 0x26 : 0x02 : key ? 0x65 : 0x41);
        if (newer) body[1] = 1;
        put(o, body);
        byte[] all = o.toByteArray();
        pes(all, pts, noLength);
        return all;
    }

    private static void put(ByteArrayOutputStream o, byte[] nal) {
        o.write(0);
        o.write(0);
        o.write(0);
        o.write(1);
        o.write(nal, 0, nal.length);
    }

    private void pes(byte[] data, long pts, boolean open) {
        int length = open ? 0 : data.length + 8;
        byte[] all = new byte[14 + data.length];
        int[] head = {0, 0, 1, 0xE0, length >> 8, length & 0xFF, 0x84, 0x80, 5, (int) (0x21 | pts >> 29 & 0x0E),
                (int) (pts >> 22 & 0xFF), (int) (pts >> 14 & 0xFE | 1), (int) (pts >> 7 & 0xFF), (int) (pts << 1 & 0xFE | 1)};
        for (int i = 0; i < head.length; i++) all[i] = (byte) head[i];
        System.arraycopy(data, 0, all, 14, data.length);
        int at = 0;
        int first = paddingFirst ? all.length % 184 : 0;
        while (at < all.length) {
            int n = Math.min(184, all.length - at);
            if (at == 0 && first > 0 && first <= 182) n = first;
            packet(all, at, n, at == 0);
            at += n;
        }
    }

    private void packet(byte[] in, int at, int n, boolean start) {
        byte[] p = new byte[TsParser.PACKET];
        int pad = 184 - n;
        p[0] = 0x47;
        p[1] = (byte) ((start ? 0x40 : 0) | VIDEO >> 8);
        p[2] = (byte) VIDEO;
        counter = counter + 1 & 0x0F;
        p[3] = (byte) ((pad > 0 ? 0x30 : 0x10) | counter);
        if (pad > 0) p[4] = (byte) (pad - 1);
        for (int i = 2; i < pad; i++) p[4 + i] = (byte) 0xFF;
        System.arraycopy(in, at, p, 4 + pad, n);
        out.write(p, 0, p.length);
    }

    byte[] bytes() {
        return out.toByteArray();
    }
}
