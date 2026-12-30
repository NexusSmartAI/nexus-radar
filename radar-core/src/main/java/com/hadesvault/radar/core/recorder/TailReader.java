/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.io.File;
import java.io.IOException;

/**
 * Reads a video that another app is still writing. A long one is not read from its begin: only the tables there, then it goes
 * on with the last key picture. It never writes. One thread only.
 */
final class TailReader implements Tail {
    /** A video up to this length is read whole; this is less than two seconds. */
    static final int NEAR = 1200 * 1024;
    /** So far back a key picture is looked for. */
    private static final int BACK = 4 * 1024 * 1024;
    private static final int HEAD = 64 * 1024;

    private final byte[] buffer = new byte[1024 * TsParser.PACKET];
    private final TsParser parser;
    private final Shelf shelf;
    private boolean extra;
    private PacketFile file;
    private long at;

    TailReader(TsParser parser, Shelf shelf) {
        this.parser = parser;
        this.shelf = shelf;
    }

    /** Before {@link #open}: each packet has four more bytes before it. */
    void extraBytes(boolean extra) {
        this.extra = extra;
    }

    /**
     * @return false when the file has no known video at its begin yet. Then nothing is open.
     */
    @Override
    public boolean open(File f) throws IOException {
        close();
        file = new PacketFile(shelf.open(f), extra);
        boolean ok = false;
        try {
            parser.reset();
            int n = fill(0, HEAD);
            parser.feed(buffer, 0, n);
            ok = parser.ready();
            if (!ok) return false;
            parser.jump();
            long size = file.length();
            at = 0;
            if (size > NEAR) {
                long key = lastKey(size);
                at = key < 0 ? size / TsParser.PACKET * TsParser.PACKET : key;
            }
            file.seek(at);
            return true;
        } finally {
            if (!ok) close();
        }
    }

    /** Hands what is new to the parser. @return number of bytes, 0 when there is nothing new */
    @Override
    public int read() throws IOException {
        int n = file.read(buffer, 0, buffer.length);
        if (n <= 0) return 0;
        at += n;
        parser.feed(buffer, 0, n);
        return n;
    }

    /** Bytes that were written and not read yet; negative when the file became shorter. */
    @Override
    public long behind() throws IOException {
        return file.length() - at;
    }

    /** Leaves out what is too old: goes on with the last key picture. @return false when there is no newer one */
    @Override
    public boolean skip() throws IOException {
        long key = lastKey(file.length());
        if (key <= at) {
            file.seek(at);
            return false;
        }
        at = key;
        file.seek(at);
        parser.jump();
        return true;
    }

    /** @return where the last key picture begins, with its settings before it; -1 when none is near the end */
    private long lastKey(long size) throws IOException {
        long to = size;
        long stop = Math.max(0, size - BACK);
        while (to > stop) {
            long from = Math.max(0, to - buffer.length);
            int n = fill(from, (int) (to - from));
            long key = lastKey(from, n);
            if (key >= 0) return key;
            if (from == 0) return -1;
            // A packet on the border, and the settings just before a key picture, must not be cut.
            to = from + 4 * TsParser.PACKET;
        }
        return -1;
    }

    private long lastKey(long from, int n) {
        int pid = parser.videoPid();
        long key = -1;
        long settings = -1;
        int i = TsParser.sync(buffer, 0, n);
        while (i + TsParser.PACKET <= n) {
            if (buffer[i] != 0x47) {
                i = TsParser.sync(buffer, i, n);
                continue;
            }
            int what = TsParser.begins(buffer, i, pid, parser.codec());
            if (what == 7) settings = key = from + i;
            else if (what == 5) key = settings >= 0 && from + i - settings <= 3 * TsParser.PACKET ? settings : from + i;
            i += TsParser.PACKET;
        }
        return key;
    }

    private int fill(long from, int count) throws IOException {
        file.seek(from);
        int n = 0;
        while (n < count) {
            int r = file.read(buffer, n, count - n);
            if (r <= 0) break;
            n += r;
        }
        return n;
    }

    @Override
    public byte[] sps() {
        return parser.sps();
    }

    @Override
    public byte[] pps() {
        return parser.pps();
    }

    @Override
    public Sps size() {
        return parser.size();
    }

    @Override
    public boolean otherVideo() {
        return parser.otherVideo();
    }

    @Override
    public VideoKind kind() {
        return extra ? VideoKind.STREAM_192 : VideoKind.STREAM;
    }

    @Override
    public void close() {
        PacketFile old = file;
        file = null;
        if (old == null) return;
        try {
            old.close();
        } catch (IOException e) {
            // It was only read.
        }
    }
}
