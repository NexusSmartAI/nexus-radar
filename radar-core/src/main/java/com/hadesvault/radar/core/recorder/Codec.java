/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

/** The two ways of coding that recorders use and that players decode in hardware. */
enum Codec {
    H264("video/avc"), H265("video/hevc");

    /** What a piece of the video is, the same numbers for both: a picture, a key picture, and the settings before it. */
    static final int OTHER = 0, PICTURE = 1, KEY = 5, SPS = 7, PPS = 8, VPS = 9;

    /** Name of the kind for Android's decoders. */
    final String mime;

    Codec(String mime) {
        this.mime = mime;
    }

    /** @param head the first byte of the piece, after its start code or length */
    int what(byte head) {
        if (this == H264) {
            int type = head & 0x1F;
            return type == PICTURE || type == KEY || type == SPS || type == PPS ? type : OTHER;
        }
        int type = head >> 1 & 0x3F;
        if (type <= 9) return PICTURE;
        if (type >= 16 && type <= 21) return KEY;
        return type == 32 ? VPS : type == 33 ? SPS : type == 34 ? PPS : OTHER;
    }
}
