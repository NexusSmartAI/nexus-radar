/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.util.Locale;

/**
 * What kind of video a file is and whether it can be read while it grows. The begin of the file decides, because recorders
 * give their files all kinds of names. The names only tell which files are worth a look.
 */
public enum VideoKind {
    /** MPEG transport stream: made to be read from any place. */
    STREAM(true),
    /** The same with four more bytes before each packet, as cameras write it on cards. */
    STREAM_192(true),
    /** Mp4 in pieces, each with its own index. */
    MP4_PIECES(true),
    /** Mp4 with one index at the end. While it is written nobody can find the pictures in it. */
    MP4_INDEX_AT_END(false),
    /** Mp4 with one index at the begin. Such a file is finished. */
    MP4_FINISHED(false),
    AVI(false),
    /** Matroska or WebM. */
    MKV(false),
    /** Known to be a video, but nothing here reads it. */
    OTHER(false),
    /** Nothing in it yet, or too little to tell. */
    NOT_YET(false);

    /** So many bytes of the begin are enough for {@link #of}, unless an mp4 has a very long head. */
    static final int HEAD = 4096;
    private static final String[] ENDINGS = {"ts", "tp", "trp", "m2ts", "m2t", "mts", "mp4", "m4v", "mov", "3gp", "avi", "mkv",
            "mpg", "mpeg", "ps", "flv", "h264", "264", "h265", "265", "hevc", "dav"};
    /** Added while the video is written; then the file gets its real name. */
    private static final String[] UNFINISHED = {"tmp", "temp", "part", "rec", "writing"};

    /** Radar can follow such a file while it is written. */
    public final boolean live;

    VideoKind(boolean live) {
        this.live = live;
    }

    /** The name is one of a video, finished or not. */
    static boolean named(String name) {
        return !name.startsWith(".") && ending(name) != null;
    }

    /** @return the ending of the video in small letters, without one that only says "not finished"; null when it is no video */
    static String ending(String name) {
        String s = finished(name).toLowerCase(Locale.ROOT);
        int dot = s.lastIndexOf('.');
        if (dot < 1) return null;
        String e = s.substring(dot + 1);
        for (String known : ENDINGS) if (known.equals(e)) return e;
        return null;
    }

    /** The name without an ending that only says "not finished". */
    static String finished(String name) {
        String s = name.toLowerCase(Locale.ROOT);
        for (String u : UNFINISHED) if (s.endsWith("." + u)) return name.substring(0, name.length() - u.length() - 1);
        return name;
    }

    /** @param head the begin of the file, count bytes of it */
    static VideoKind of(byte[] head, int count) {
        if (count < 16) return NOT_YET;
        boolean zeros = true;
        for (int i = 0; i < count && zeros; i++) zeros = head[i] == 0;
        if (zeros) return NOT_YET; // The room is there, the video is not.
        int plain = packets(head, count, 0, TsParser.PACKET);
        int longer = packets(head, count, 4, TsParser.PACKET + 4);
        if (plain == YES) return STREAM;
        if (longer == YES) return STREAM_192;
        if (plain == PERHAPS || longer == PERHAPS) return NOT_YET;
        if (is(head, 4, "ftyp") || is(head, 4, "moov") || is(head, 4, "mdat") || is(head, 4, "free") || is(head, 4, "wide")
                || is(head, 4, "styp")) {
            return mp4(head, count);
        }
        if (is(head, 0, "RIFF")) return is(head, 8, "AVI ") ? AVI : OTHER;
        if (number(head, 0) == 0x1A45DFA3) return MKV;
        // Begins in the middle of a packet; the parser finds the next one.
        for (int i = 1; i < TsParser.PACKET && i + 5 * TsParser.PACKET <= count; i++) {
            if (packets(head, count, i, TsParser.PACKET) == YES) return STREAM;
        }
        return OTHER;
    }

    private static final int NO = 0, PERHAPS = 1, YES = 2;

    /** The begin of a new video comes in pieces, and where its size is known before its bytes there are zeros. */
    private static int packets(byte[] in, int count, int first, int size) {
        int seen = 0;
        for (int i = first; i < count && seen < 5; i += size, seen++) {
            if (in[i] != 0x47) return seen > 0 && in[i] == 0 ? PERHAPS : NO;
        }
        return seen >= 2 ? YES : seen == 1 ? PERHAPS : NO;
    }

    private static VideoKind mp4(byte[] in, int count) {
        long at = 0;
        while (at + 8 <= count) {
            int i = (int) at;
            long size = number(in, i) & 0xFFFFFFFFL;
            if (is(in, i + 4, "mdat")) return MP4_INDEX_AT_END;
            if (is(in, i + 4, "moof")) return MP4_PIECES;
            if (is(in, i + 4, "moov")) {
                if (size < 8) return NOT_YET;
                for (int k = i + 8; k + 4 <= Math.min(count, at + size); k++) if (is(in, k, "mvex")) return MP4_PIECES;
                // The index of a video in pieces is short; a long one belongs to a finished video.
                return at + size > count && count < HEAD ? NOT_YET : MP4_FINISHED;
            }
            if (size < 8) return NOT_YET;
            // Room for an index that will be written at the end.
            if (is(in, i + 4, "free") && at + size > count) return count < HEAD ? NOT_YET : MP4_INDEX_AT_END;
            at += size;
        }
        return NOT_YET;
    }

    static boolean is(byte[] in, int at, String word) {
        if (at < 0 || at + word.length() > in.length) return false;
        for (int i = 0; i < word.length(); i++) if (in[at + i] != word.charAt(i)) return false;
        return true;
    }

    static int number(byte[] in, int at) {
        return in[at] << 24 | (in[at + 1] & 0xFF) << 16 | (in[at + 2] & 0xFF) << 8 | in[at + 3] & 0xFF;
    }
}
