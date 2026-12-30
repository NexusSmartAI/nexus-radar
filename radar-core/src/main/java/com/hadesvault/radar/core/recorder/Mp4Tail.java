/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;

/**
 * Reads an mp4 video that is written in pieces: each has a small index of its own, followed by its pictures, so it can be read
 * as soon as it is there. A piece comes to the file as a whole, so its first pictures are as old as the piece is long. An mp4
 * with only one index at its end cannot be read before it is finished; that is no matter of this class.
 */
final class Mp4Tail implements Tail {
    private static final int MOST_INDEX = 1024 * 1024, MOST_PICTURE = 4 * 1024 * 1024, MOST_PICTURES = 20_000;
    /** So many pieces are looked at from the end, until one begins with a key picture. */
    private static final int PIECES = 32;
    private static final byte[] NONE = {};

    private final TsParser.Units units;
    private final byte[] head = new byte[16];
    private final Shelf shelf;
    private Shelf.Video file;
    /** All before this place is done with. */
    private long at;
    /** Where the next box begins. */
    private long next;

    // The video as its first index describes it.
    private int track;
    private int scale;
    private Codec codec;
    private boolean other;
    /** Bytes that tell the length of a piece of a picture. */
    private int lengthBytes;
    private byte[] vps;
    private byte[] sps;
    private byte[] pps;
    private byte[] joined;
    private int usualTicks, usualSize, usualFlags;

    // The pictures of the present piece.
    private int count;
    private int done;
    private long[] places = new long[64];
    private int[] sizes = new int[64];
    private long[] times = new long[64];
    private boolean[] keys = new boolean[64];
    /** Some writers do not say when a piece begins; then the lengths of all before it are added up. */
    private boolean timed;
    /** The time at the end of the last piece. */
    private long after;
    private boolean needKey = true;
    private byte[] unit = new byte[256 * 1024];
    private byte[] shifted = NONE;

    Mp4Tail(TsParser.Units units, Shelf shelf) {
        this.units = units;
        this.shelf = shelf;
    }

    @Override
    public boolean open(File f) throws IOException {
        close();
        file = shelf.open(f);
        boolean ok = false;
        try {
            track = 0;
            other = false;
            sps = pps = vps = joined = null;
            at = next = after = 0;
            count = done = 0;
            needKey = true;
            long size = file.length();
            while (track == 0 && !other) {
                long end = box(next, size);
                if (end < 0) return false;
                if (is("moov")) index(load(next, end));
                next = end;
            }
            if (other) return false;
            at = next;
            if (size - at > TailReader.NEAR) skip();
            ok = true;
            return true;
        } finally {
            if (!ok) close();
        }
    }

    /**
     * Reads the head of a box.
     *
     * @return the place after the box, or -1 when it is not there as a whole
     */
    private long box(long from, long size) throws IOException {
        if (from + 8 > size) return -1;
        file.seek(from);
        file.readAll(head, 0, 8);
        long length = VideoKind.number(head, 0) & 0xFFFFFFFFL;
        if (length == 1) {
            if (from + 16 > size) return -1;
            file.readAll(head, 8, 8);
            length = (long) VideoKind.number(head, 8) << 32 | VideoKind.number(head, 12) & 0xFFFFFFFFL;
            if (length < 16) throw new IOException("mp4 box");
        } else if (length < 8) {
            // 0: up to the end of the file, so the writer does not know it yet.
            if (length == 0) return -1;
            throw new IOException("mp4 box");
        }
        return length > size - from ? -1 : from + length;
    }

    private boolean is(String name) {
        return VideoKind.is(head, 4, name);
    }

    /** A whole box, with its head. */
    private byte[] load(long from, long end) throws IOException {
        if (end - from > MOST_INDEX) throw new IOException("mp4 index too big");
        byte[] all = new byte[(int) (end - from)];
        file.seek(from);
        file.readAll(all, 0, all.length);
        return all;
    }

    /** @return where the content of the wanted box inside of these bytes begins, or -1. Its end is in {@link #boxEnd}. */
    private int find(byte[] in, int from, int end, String name) {
        int i = from;
        while (i + 8 <= end) {
            long length = VideoKind.number(in, i) & 0xFFFFFFFFL;
            if (length < 8 || length > end - i) return -1;
            if (VideoKind.is(in, i + 4, name)) {
                boxEnd = i + (int) length;
                return i + 8;
            }
            i += (int) length;
        }
        return -1;
    }

    private int boxEnd;

    private void index(byte[] in) throws IOException {
        try {
            int from = 8;
            int trak;
            while (track == 0 && (trak = find(in, from, in.length, "trak")) >= 0) {
                int end = from = boxEnd;
                track(in, trak, end);
            }
            if (track == 0) {
                other = true;
                return;
            }
            int extend = find(in, 8, in.length, "mvex");
            int end = boxEnd;
            int usual;
            while (extend >= 0 && (usual = find(in, extend, end, "trex")) >= 0) {
                extend = boxEnd;
                if (VideoKind.number(in, usual + 4) != track) continue;
                usualTicks = VideoKind.number(in, usual + 12);
                usualSize = VideoKind.number(in, usual + 16);
                usualFlags = VideoKind.number(in, usual + 20);
            }
        } catch (IndexOutOfBoundsException e) {
            throw new IOException("mp4 index", e);
        }
    }

    private void track(byte[] in, int trak, int end) {
        int name = find(in, trak, end, "tkhd");
        if (name < 0) return;
        int id = VideoKind.number(in, name + (in[name] == 1 ? 20 : 12));
        int media = find(in, trak, end, "mdia");
        if (media < 0) return;
        int mediaEnd = boxEnd;
        int kind = find(in, media, mediaEnd, "hdlr");
        if (kind < 0 || !VideoKind.is(in, kind + 8, "vide")) return;
        int time = find(in, media, mediaEnd, "mdhd");
        if (time < 0) return;
        int ticks = VideoKind.number(in, time + (in[time] == 1 ? 20 : 12));
        int i = find(in, media, mediaEnd, "minf");
        if (i >= 0) i = find(in, i, boxEnd, "stbl");
        if (i >= 0) i = find(in, i, boxEnd, "stsd");
        if (i < 0 || ticks <= 0) return;
        // Version, number of entries, then the first one: its head and 78 bytes before the boxes inside of it.
        int entry = i + 8;
        int entryEnd = Math.min(boxEnd, entry + VideoKind.number(in, entry));
        int set = find(in, entry + 86, entryEnd, "avcC");
        if (set >= 0) {
            codec = Codec.H264;
            avc(in, set);
        } else if ((set = find(in, entry + 86, entryEnd, "hvcC")) >= 0) {
            codec = Codec.H265;
            hevc(in, set);
        }
        if (set < 0) return;
        scale = ticks;
        track = id;
    }

    private void avc(byte[] in, int at) {
        lengthBytes = 4;
        // Nothing in it: the settings come with the pictures.
        if (boxEnd - at < 7) return;
        lengthBytes = (in[at + 4] & 3) + 1;
        int i = at + 5;
        for (int kind = 0; kind < 2; kind++) {
            int n = in[i++] & (kind == 0 ? 0x1F : 0xFF);
            for (int k = 0; k < n; k++) i = set(in, i);
        }
    }

    private void hevc(byte[] in, int at) {
        lengthBytes = 4;
        if (boxEnd - at < 23) return;
        lengthBytes = (in[at + 21] & 3) + 1;
        int i = at + 23;
        for (int n = in[at + 22] & 0xFF; n > 0; n--) {
            int many = (in[i + 1] & 0xFF) << 8 | in[i + 2] & 0xFF;
            i += 3;
            for (int k = 0; k < many; k++) i = set(in, i);
        }
    }

    /** One piece of the settings, with two bytes for its length. @return the place after it */
    private int set(byte[] in, int at) {
        int n = (in[at] & 0xFF) << 8 | in[at + 1] & 0xFF;
        if (n > 0) keep(in, at + 2, n);
        return at + 2 + n;
    }

    private void keep(byte[] in, int from, int n) {
        int what = codec.what(in[from]);
        byte[] old = what == Codec.SPS ? sps : what == Codec.PPS ? pps : vps;
        if (what < Codec.SPS || old != null && same(old, in, from, n)) return;
        byte[] now = Arrays.copyOfRange(in, from, from + n);
        if (what == Codec.SPS) sps = now;
        else if (what == Codec.PPS) pps = now;
        else vps = now;
        joined = null;
    }

    private static boolean same(byte[] a, byte[] in, int from, int n) {
        if (a.length != n) return false;
        for (int i = 0; i < n; i++) if (a[i] != in[from + i]) return false;
        return true;
    }

    @Override
    public int read() throws IOException {
        long size = file.length();
        if (done < count) return picture(size);
        long before = next;
        long end = box(next, size);
        if (end < 0) return 0;
        if (is("moof")) piece(next, end);
        next = end;
        // The pictures lie behind the index, inside of the next box; their places are known already.
        if (done == count) at = next;
        return (int) Math.min(Integer.MAX_VALUE, end - before);
    }

    private int picture(long size) throws IOException {
        long from = places[done];
        int n = sizes[done];
        if (from + n > size) return 0;
        long pts = times[done] * 90_000 / scale;
        boolean key = keys[done];
        done++;
        at = Math.max(at, from + n);
        if (needKey && !key) return Math.max(1, n);
        if (unit.length < n) unit = new byte[Math.min(MOST_PICTURE, n + n / 2)];
        file.seek(from);
        file.readAll(unit, 0, n);
        int length = starts(n);
        if (length > 0) {
            needKey = false;
            units.unit(length == n && lengthBytes == 4 ? unit : shifted, length, pts, key);
        }
        return Math.max(1, n);
    }

    /** Puts start codes in the place of the lengths. @return bytes of the picture, or 0 when it is damaged */
    private int starts(int n) {
        int out = 0;
        boolean here = lengthBytes == 4;
        if (!here && shifted.length < n * 2 + 8) shifted = new byte[Math.max(n * 2 + 8, 256 * 1024)];
        int i = 0;
        while (i + lengthBytes < n) {
            long length = 0;
            for (int k = 0; k < lengthBytes; k++) length = length << 8 | unit[i + k] & 0xFF;
            int from = i + lengthBytes;
            if (length < 1 || length > n - from) return 0;
            keep(unit, from, (int) length);
            if (here) {
                unit[i] = unit[i + 1] = unit[i + 2] = 0;
                unit[i + 3] = 1;
            } else {
                if (out + 4 + length > shifted.length) shifted = Arrays.copyOf(shifted, 2 * shifted.length + (int) length);
                shifted[out] = shifted[out + 1] = shifted[out + 2] = 0;
                shifted[out + 3] = 1;
                System.arraycopy(unit, from, shifted, out + 4, (int) length);
            }
            out += 4 + (int) length;
            i = from + (int) length;
        }
        return i == n ? out : 0;
    }

    /** Reads the index of a piece: places, sizes and times of its pictures. */
    private void piece(long from, long end) throws IOException {
        count = done = 0;
        byte[] in = load(from, end);
        try {
            int i = 8;
            int traf;
            while ((traf = find(in, i, in.length, "traf")) >= 0) {
                i = boxEnd;
                pictures(in, traf, i, from);
            }
        } catch (IndexOutOfBoundsException e) {
            count = done = 0;
            throw new IOException("mp4 piece", e);
        }
    }

    private void pictures(byte[] in, int traf, int end, long moof) throws IOException {
        int i = find(in, traf, end, "tfhd");
        if (i < 0 || VideoKind.number(in, i + 4) != track) return;
        int has = VideoKind.number(in, i) & 0xFFFFFF;
        int p = i + 8;
        long base = moof;
        if ((has & 1) != 0) {
            base = big(in, p);
            p += 8;
        }
        if ((has & 2) != 0) p += 4;
        int ticks = usualTicks, size = usualSize, flags = usualFlags;
        if ((has & 8) != 0) {
            ticks = VideoKind.number(in, p);
            p += 4;
        }
        if ((has & 0x10) != 0) {
            size = VideoKind.number(in, p);
            p += 4;
        }
        if ((has & 0x20) != 0) flags = VideoKind.number(in, p);
        i = find(in, traf, end, "tfdt");
        timed = i >= 0;
        long time = i < 0 ? after : in[i] == 1 ? big(in, i + 4) : VideoKind.number(in, i + 4) & 0xFFFFFFFFL;
        int run;
        int from = traf;
        long place = base;
        while ((run = find(in, from, end, "trun")) >= 0) {
            from = boxEnd;
            int head = VideoKind.number(in, run);
            int n = VideoKind.number(in, run + 4);
            if (n < 0 || count + n > MOST_PICTURES) throw new IOException("mp4 piece too long");
            room(count + n);
            p = run + 8;
            if ((head & 1) != 0) {
                place = base + VideoKind.number(in, p);
                p += 4;
            }
            int first = flags;
            if ((head & 4) != 0) {
                first = VideoKind.number(in, p);
                p += 4;
            }
            for (int k = 0; k < n; k++) {
                int long1 = ticks, bytes = size, mark = k == 0 ? first : flags;
                if ((head & 0x100) != 0) {
                    long1 = VideoKind.number(in, p);
                    p += 4;
                }
                if ((head & 0x200) != 0) {
                    bytes = VideoKind.number(in, p);
                    p += 4;
                }
                if ((head & 0x400) != 0) {
                    mark = VideoKind.number(in, p);
                    p += 4;
                }
                int later = 0;
                if ((head & 0x800) != 0) {
                    later = VideoKind.number(in, p);
                    p += 4;
                }
                if (bytes < 1 || bytes > MOST_PICTURE) throw new IOException("mp4 picture size");
                places[count] = place;
                sizes[count] = bytes;
                times[count] = time + later;
                keys[count++] = (mark & 0x10000) == 0;
                place += bytes;
                time += long1 & 0xFFFFFFFFL;
            }
        }
        after = time;
    }

    private void room(int n) {
        if (n <= sizes.length) return;
        int to = Math.max(n, 2 * sizes.length);
        places = Arrays.copyOf(places, to);
        sizes = Arrays.copyOf(sizes, to);
        times = Arrays.copyOf(times, to);
        keys = Arrays.copyOf(keys, to);
    }

    private static long big(byte[] in, int at) {
        return (long) VideoKind.number(in, at) << 32 | VideoKind.number(in, at + 4) & 0xFFFFFFFFL;
    }

    @Override
    public long behind() throws IOException {
        return file.length() - at;
    }

    @Override
    public boolean skip() throws IOException {
        long size = file.length();
        long[] last = new long[PIECES];
        long[] begin = new long[PIECES];
        int n = 0;
        long from = next;
        long end;
        int oldCount = count;
        int oldDone = done;
        // Only the heads are read, two for each piece; and the index too where its time is not said.
        while ((end = box(from, size)) >= 0) {
            if (is("moof")) {
                last[n % PIECES] = from;
                begin[n % PIECES] = after;
                if (n++ == 0 || !timed) piece(from, end);
            }
            from = end;
        }
        long whole = after;
        for (int i = n - 1; i >= Math.max(0, n - PIECES); i--) {
            long place = last[i % PIECES];
            after = begin[i % PIECES];
            end = box(place, size);
            piece(place, end);
            if (count == 0 || !keys[0]) continue;
            at = place;
            next = end;
            needKey = true;
            return true;
        }
        if (n == 0) {
            count = oldCount;
            done = oldDone;
            return false;
        }
        // No key picture so far back: the present piece was left, so it goes on behind it.
        count = done = 0;
        needKey = true;
        at = next = from;
        after = whole;
        return false;
    }

    @Override
    public byte[] sps() {
        if (codec != Codec.H265) return sps;
        if (joined == null) joined = TsParser.join(vps, sps, pps);
        return joined;
    }

    @Override
    public byte[] pps() {
        return codec == Codec.H265 ? NONE : pps;
    }

    @Override
    public Sps size() {
        return codec == Codec.H265 ? HevcSps.read(sps) : Sps.read(sps);
    }

    @Override
    public boolean otherVideo() {
        return other;
    }

    @Override
    public VideoKind kind() {
        return VideoKind.MP4_PIECES;
    }

    @Override
    public void close() {
        Shelf.Video old = file;
        file = null;
        if (old == null) return;
        try {
            old.close();
        } catch (IOException e) {
            // It was only read.
        }
    }
}
