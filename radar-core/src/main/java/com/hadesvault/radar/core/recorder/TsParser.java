/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.util.Arrays;

/**
 * Takes the video out of an MPEG transport stream while it is still being written: any piece of the file goes in, whole
 * coded pictures come out. Nothing is allocated for a packet. After a gap or a damaged packet it goes on with the next key
 * picture, because the pictures between would be shown wrong. One thread only.
 */
final class TsParser {
    interface Units {
        /**
         * One coded picture, with the settings of the video before it when they came just before.
         *
         * @param data   valid only during the call; the picture begins at 0
         * @param pts    time in the video, in 1/90000 s
         * @param key    can be shown without the pictures before it
         */
        void unit(byte[] data, int length, long pts, boolean key);
    }

    static final int PACKET = 188;
    static final int NO = -1;
    private static final byte SYNC = 0x47;
    private static final int H264 = 0x1b, H265 = 0x24;
    private static final byte[] NONE = {};
    private static final int FIRST_ROOM = 512 * 1024;
    /** A picture of this size does not come from a recorder. */
    private static final int MAX_ROOM = 4 * 1024 * 1024;

    private final Units units;
    private final byte[] carry = new byte[PACKET];
    private int carried;
    private int tablePid = NO;
    private int videoPid = NO;
    private boolean otherVideo;

    private byte[] unit = new byte[FIRST_ROOM];
    private int length;
    /** Begin of the present packet of the elementary stream in the unit. */
    private int pesAt;
    /** Its length as written, or 0: not known. */
    private int pesLength;
    private long pts;
    private boolean open;
    private boolean needKey = true;
    private int counter = NO;
    /** A stream without a length ends with a filled up packet. Taken back when this writer does it in another way. */
    private boolean paddingEnds = true;
    private boolean endedByPadding;
    private Codec codec = Codec.H264;
    /** Only H.265 has it. */
    private byte[] vps;
    private byte[] sps;
    private byte[] pps;
    private byte[] joined;
    private int losses;

    TsParser(Units units) {
        this.units = units;
    }

    /** Another file. */
    void reset() {
        jump();
        tablePid = videoPid = NO;
        otherVideo = false;
        vps = joined = null;
        paddingEnds = true;
    }

    /** Another place in the same file: the streams stay known. */
    void jump() {
        carried = 0;
        counter = NO;
        open = endedByPadding = false;
        length = 0;
        needKey = true;
    }

    /** The video stream is found. */
    boolean ready() {
        return videoPid != NO;
    }

    int videoPid() {
        return videoPid;
    }

    /** The file holds a video, but in a form that is not known here. */
    boolean otherVideo() {
        return otherVideo && videoPid == NO;
    }

    /** The newest settings of the video, without the first start code; null before the first. For H.265 all three kinds of them. */
    byte[] sps() {
        if (codec == Codec.H264) return sps;
        if (joined == null) joined = join(vps, sps, pps);
        return joined;
    }

    /** Empty for H.265. */
    byte[] pps() {
        return codec == Codec.H264 ? pps : NONE;
    }

    /** From the newest settings, or null. */
    Sps size() {
        return codec == Codec.H264 ? Sps.read(sps) : HevcSps.read(sps);
    }

    Codec codec() {
        return codec;
    }

    /** All settings of H.265 in one piece, with start codes between them; null while one is missing. */
    static byte[] join(byte[] vps, byte[] sps, byte[] pps) {
        if (vps == null || sps == null || pps == null) return null;
        byte[] out = Arrays.copyOf(vps, vps.length + sps.length + pps.length + 8);
        int at = vps.length;
        for (byte[] next : new byte[][]{sps, pps}) {
            out[at + 3] = 1;
            System.arraycopy(next, 0, out, at + 4, next.length);
            at += 4 + next.length;
        }
        return out;
    }

    /** How often something was missing. */
    int losses() {
        return losses;
    }

    void feed(byte[] in, int from, int count) {
        int end = from + count;
        int at = from;
        if (carried > 0) {
            int n = Math.min(PACKET - carried, count);
            System.arraycopy(in, at, carry, carried, n);
            carried += n;
            at += n;
            if (carried < PACKET) return;
            carried = 0;
            packet(carry, 0);
        }
        while (at < end) {
            if (in[at] != SYNC) {
                lost();
                at = sync(in, at, end);
                continue;
            }
            if (end - at < PACKET) {
                carried = end - at;
                System.arraycopy(in, at, carry, 0, carried);
                return;
            }
            packet(in, at);
            at += PACKET;
        }
    }

    /** @return the next place where packets begin, as far as this piece shows it; end when there is none */
    static int sync(byte[] in, int from, int end) {
        for (int i = from; i < end; i++) {
            if (in[i] == SYNC && (i + PACKET >= end || in[i + PACKET] == SYNC)
                    && (i + 2 * PACKET >= end || in[i + 2 * PACKET] == SYNC)) return i;
        }
        return end;
    }

    private void lost() {
        losses++;
        open = endedByPadding = false;
        length = 0;
        needKey = true;
        counter = NO;
    }

    private void packet(byte[] in, int at) {
        int pid = (in[at + 1] & 0x1F) << 8 | in[at + 2] & 0xFF;
        if (pid != 0 && pid != tablePid && pid != videoPid) return;
        if ((in[at + 1] & 0x80) != 0) {
            lost();
            return;
        }
        boolean start = (in[at + 1] & 0x40) != 0;
        int body = body(in, at);
        int end = at + PACKET;
        if (body >= end) return;
        if (pid == videoPid) {
            video(in, at, body, end, start);
        } else if (start) {
            int table = body + 1 + (in[body] & 0xFF);
            if (pid == 0) programs(in, table, end);
            else streams(in, table, end);
        }
    }

    /** Where the content of a packet begins; its end when it has none. */
    private static int body(byte[] in, int at) {
        int form = in[at + 3] >> 4 & 3;
        if ((form & 1) == 0) return at + PACKET;
        return at + 4 + ((form & 2) == 0 ? 0 : 1 + (in[at + 4] & 0xFF));
    }

    private void programs(byte[] in, int at, int end) {
        if (at + 12 > end || in[at] != 0) return;
        int last = Math.min(end, at + 3 + ((in[at + 1] & 0x0F) << 8 | in[at + 2] & 0xFF) - 4);
        for (int i = at + 8; i + 4 <= last; i += 4) {
            if (in[i] == 0 && in[i + 1] == 0) continue; // The network, not a program.
            tablePid = (in[i + 2] & 0x1F) << 8 | in[i + 3] & 0xFF;
            return;
        }
    }

    private void streams(byte[] in, int at, int end) {
        if (at + 12 > end || in[at] != 2) return;
        int last = Math.min(end, at + 3 + ((in[at + 1] & 0x0F) << 8 | in[at + 2] & 0xFF) - 4);
        int i = at + 12 + ((in[at + 10] & 0x0F) << 8 | in[at + 11] & 0xFF);
        while (i + 5 <= last) {
            int type = in[i] & 0xFF;
            if (type == H264 || type == H265) {
                Codec now = type == H264 ? Codec.H264 : Codec.H265;
                if (now != codec) vps = sps = pps = joined = null; // From another file.
                codec = now;
                videoPid = (in[i + 1] & 0x1F) << 8 | in[i + 2] & 0xFF;
                return;
            }
            otherVideo |= type == 0x01 || type == 0x02 || type == 0x10;
            i += 5 + ((in[i + 3] & 0x0F) << 8 | in[i + 4] & 0xFF);
        }
    }

    private void video(byte[] in, int at, int body, int end, boolean start) {
        int now = in[at + 3] & 0x0F;
        if (counter == now) return; // Sent twice.
        if (counter != NO && now != (counter + 1 & 0x0F)) lost();
        counter = now;
        boolean padded = (in[at + 3] & 0x20) != 0;
        if (start) {
            finish();
            begin(in, body, end);
            padded = false; // The first one may be padded for other reasons.
        } else if (open) {
            append(in, body, end);
        } else {
            if (!endedByPadding) return;
            // It did not end there. This picture is cut, and from now on only the next one ends one.
            paddingEnds = false;
            lost();
            return;
        }
        if (!open) return;
        if (pesLength > 0 ? length - pesAt >= pesLength : padded && paddingEnds) {
            boolean guessed = pesLength == 0;
            finish();
            endedByPadding = guessed;
        }
    }

    private void begin(byte[] in, int at, int end) {
        endedByPadding = false;
        if (at + 9 > end || in[at] != 0 || in[at + 1] != 0 || in[at + 2] != 1) {
            lost();
            return;
        }
        int written = (in[at + 4] & 0xFF) << 8 | in[at + 5] & 0xFF;
        int head = 9 + (in[at + 8] & 0xFF);
        if ((in[at + 7] & 0x80) != 0 && at + 14 <= end) {
            pts = (in[at + 9] >> 1 & 7L) << 30 | (in[at + 10] & 0xFFL) << 22 | (in[at + 11] >> 1 & 0x7FL) << 15
                    | (in[at + 12] & 0xFFL) << 7 | in[at + 13] >> 1 & 0x7FL;
        }
        pesLength = written == 0 ? 0 : Math.max(1, written + 6 - head);
        pesAt = length;
        open = true;
        append(in, at + head, end);
    }

    private void append(byte[] in, int from, int end) {
        int n = end - from;
        if (n <= 0) return;
        if (length + n > unit.length) {
            if (unit.length >= MAX_ROOM) {
                lost();
                return;
            }
            unit = Arrays.copyOf(unit, unit.length * 2);
        }
        System.arraycopy(in, from, unit, length, n);
        length += n;
    }

    /** The settings of the video can come alone; then they wait for their picture. */
    private void finish() {
        if (!open) return;
        open = false;
        int kind = 0;
        int at = pesAt;
        while (kind == 0 && (at = nal(unit, at, length)) < length) {
            int type = codec.what(unit[at]);
            if (type == 5 || type == 1) kind = type;
            else if (type == 7) sps = keep(sps, at);
            else if (type == 8) pps = keep(pps, at);
            else if (type == 9) vps = keep(vps, at);
        }
        if (kind == 0) return;
        int size = length;
        length = 0;
        if (needKey && kind != 5) return;
        needKey = false;
        units.unit(unit, size, pts, kind == 5);
    }

    private byte[] keep(byte[] old, int at) {
        int end = nal(unit, at, length);
        if (end < length) end -= 3;
        while (end > at + 1 && unit[end - 1] == 0) end--;
        if (old != null && old.length == end - at) {
            int i = 0;
            while (i < old.length && old[i] == unit[at + i]) i++;
            if (i == old.length) return old;
        }
        joined = null;
        return Arrays.copyOfRange(unit, at, end);
    }

    /** @return the place after the next start code, or end */
    static int nal(byte[] in, int from, int end) {
        for (int i = from; i + 3 < end; i++) {
            if (in[i + 2] > 1 || in[i + 2] < 0) i += 2;
            else if (in[i] == 0 && in[i + 1] == 0 && in[i + 2] == 1) return i + 3;
        }
        return end;
    }

    /**
     * What begins in a packet of the video: 7 for the settings before a key picture, 5 for a key picture, 1 for another
     * picture, 0 when nothing begins here or it is not known.
     */
    static int begins(byte[] in, int at, int pid, Codec codec) {
        if (in[at] != SYNC || (in[at + 1] & 0x40) == 0) return 0;
        if (((in[at + 1] & 0x1F) << 8 | in[at + 2] & 0xFF) != pid) return 0;
        int body = body(in, at);
        int end = at + PACKET;
        if (body + 9 > end) return 0;
        int i = body + 9 + (in[body + 8] & 0xFF);
        while (i < end && (i = nal(in, i, end)) < end) {
            int type = codec.what(in[i]);
            if (type == 9) return 7;
            if (type == 7 || type == 5 || type == 1) return type;
        }
        return 0;
    }
}
