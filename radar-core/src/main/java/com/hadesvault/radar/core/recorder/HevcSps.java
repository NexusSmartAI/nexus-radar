/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

/**
 * The size of an H.265 video, read from its sequence parameter set. The parts behind the size are not read: whether pictures
 * wait for later ones stands before them, and the range of the brightness counts as the usual one, 16 to 235.
 */
final class HevcSps {
    private HevcSps() {
    }

    /** @param nal without start code. @return null when it cannot be read */
    static Sps read(byte[] nal) {
        if (nal == null || nal.length < 16 || Codec.H265.what(nal[0]) != Codec.SPS) return null;
        try {
            return read(new BitReader(nal, 2));
        } catch (IndexOutOfBoundsException | IllegalStateException e) {
            return null;
        }
    }

    private static Sps read(BitReader in) {
        in.skip(4);
        int layers = in.bits(3);
        in.skip(1);
        in.skip(88); // Profile of the whole video.
        in.skip(8);
        boolean[] profile = new boolean[layers];
        boolean[] level = new boolean[layers];
        for (int i = 0; i < layers; i++) {
            profile[i] = in.bit() != 0;
            level[i] = in.bit() != 0;
        }
        if (layers > 0) in.skip(2 * (8 - layers));
        for (int i = 0; i < layers; i++) in.skip((profile[i] ? 88 : 0) + (level[i] ? 8 : 0));
        in.number();
        if (in.number() != 1) return null; // Only 4:2:0 is read here.
        int w = in.number();
        int h = in.number();
        if (w < 1 || h < 1 || w > 8192 || h > 8192) return null;
        int l = 0, r = 0, t = 0, b = 0;
        if (in.bit() != 0) {
            l = in.number() * 2;
            r = in.number() * 2;
            t = in.number() * 2;
            b = in.number() * 2;
        }
        if (l < 0 || r < 0 || t < 0 || b < 0 || l + r >= w || t + b >= h) return null;
        // Ten bits a point come out of the decoder in a form that is not read here.
        if (in.number() != 0 || in.number() != 0) return null;
        in.number();
        boolean each = in.bit() != 0;
        int reorder = -1;
        for (int i = each ? 0 : layers; i <= layers; i++) {
            in.number();
            reorder = in.number();
            in.number();
        }
        return new Sps(Codec.H265, w, h, l, t, w - l - r, h - t - b, false, reorder);
    }
}
