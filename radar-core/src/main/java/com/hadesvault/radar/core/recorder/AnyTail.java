/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.io.File;
import java.io.IOException;

/** Looks at the begin of a file and takes the reader for its kind. */
final class AnyTail implements Tail {
    private final TsParser.Units units;
    private final Shelf shelf;
    private final byte[] head = new byte[VideoKind.HEAD];
    private TailReader stream;
    private Mp4Tail pieces;
    /** The one for the present file, or null. */
    private Tail now;
    private VideoKind kind = VideoKind.NOT_YET;

    AnyTail(TsParser.Units units, Shelf shelf) {
        this.units = units;
        this.shelf = shelf;
    }

    @Override
    public boolean open(File f) throws IOException {
        close();
        now = null;
        kind = VideoKind.NOT_YET;
        int n = 0;
        try (Shelf.Video in = shelf.open(f)) {
            int r;
            while (n < head.length && (r = in.read(head, n, head.length - n)) > 0) n += r;
        }
        kind = VideoKind.of(head, n);
        switch (kind) {
            case STREAM:
            case STREAM_192:
                if (stream == null) stream = new TailReader(new TsParser(units), shelf);
                stream.extraBytes(kind == VideoKind.STREAM_192);
                now = stream;
                break;
            case MP4_PIECES:
                if (pieces == null) pieces = new Mp4Tail(units, shelf);
                now = pieces;
                break;
            default:
                return false;
        }
        return now.open(f);
    }

    @Override
    public int read() throws IOException {
        return now.read();
    }

    @Override
    public long behind() throws IOException {
        return now.behind();
    }

    @Override
    public boolean skip() throws IOException {
        return now.skip();
    }

    @Override
    public byte[] sps() {
        return now == null ? null : now.sps();
    }

    @Override
    public byte[] pps() {
        return now == null ? null : now.pps();
    }

    @Override
    public Sps size() {
        return now == null ? null : now.size();
    }

    @Override
    public boolean otherVideo() {
        return kind != VideoKind.NOT_YET && (now == null || now.otherVideo());
    }

    @Override
    public VideoKind kind() {
        return kind;
    }

    @Override
    public void close() {
        if (now != null) now.close();
    }
}
