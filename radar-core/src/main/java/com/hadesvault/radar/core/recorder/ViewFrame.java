/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import com.hadesvault.radar.core.MemoryCare;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.RawFrame;
import com.hadesvault.radar.core.source.SourceConfig;

import java.util.Arrays;

/**
 * One of the views in the picture of the recorder; usually there are four, front and rear above, left and right below. Thread
 * of the recorder only.
 */
public final class ViewFrame implements RawFrame {
    /** So many sizes are kept ready: detection, search for movement, live page, panel, widget, window. */
    private static final int READERS = 8;

    /** The part of the picture, in thousandths. */
    private final int left, top, right, bottom;
    private final PartReader[] readers = new PartReader[READERS];
    private final long[] sizes = new long[READERS];
    private int next;
    private int memoryRound = MemoryCare.round();
    private RecorderPicture picture;
    private boolean mirror;
    private boolean read;
    private boolean detected;

    /** A view at its usual place. */
    public ViewFrame(Place place) {
        this(SourceConfig.recorder(place));
    }

    public ViewFrame(SourceConfig view) {
        left = view.partLeft;
        top = view.partTop;
        right = view.partRight;
        bottom = view.partBottom;
    }

    public boolean shows(SourceConfig view) {
        return left == view.partLeft && top == view.partTop && right == view.partRight && bottom == view.partBottom;
    }

    /** @param picture null when it is over */
    public void set(RecorderPicture picture, boolean mirror) {
        this.picture = picture;
        this.mirror = mirror;
        read = detected = false;
        if (memoryRound == MemoryCare.round()) return;
        memoryRound = MemoryCare.round();
        Arrays.fill(readers, null);
    }

    /** The detection or the search for movement has used this picture; showing it does not count. */
    public boolean read() {
        return read;
    }

    /** It was read in colour, which only the detection does. */
    public boolean detected() {
        return detected;
    }

    @Override
    public int width() {
        return picture.width() * (right - left) / 1000;
    }

    @Override
    public int height() {
        return picture.height() * (bottom - top) / 1000;
    }

    @Override
    public long takenMs() {
        return picture.takenMs();
    }

    @Override
    public void rgb(byte[] out, int width, int height) {
        reader(width, height).rgb(picture.yuv(), out);
        read = detected = true;
    }

    @Override
    public void grey(byte[] out, int width, int height) {
        reader(width, height).grey(picture.yuv(), out);
        read = true;
    }

    @Override
    public void argb(int[] out, int width, int height) {
        reader(width, height).argb(picture.yuv(), out);
    }

    @Override
    public boolean rgb565(short[] out, int width, int height) {
        reader(width, height).rgb565(picture.yuv(), out);
        return true;
    }

    @Override
    public boolean greyRows(byte[] out, int from, int to) {
        reader(width(), height()).grey(picture.yuv(), out, from, to);
        return true;
    }

    private PartReader reader(int width, int height) {
        long size = (long) width << 32 | height;
        int at = 0;
        while (at < READERS && (readers[at] == null || sizes[at] != size)) at++;
        if (at == READERS) {
            at = next;
            next = (next + 1) % READERS;
            if (readers[at] == null) readers[at] = new PartReader();
            sizes[at] = size;
        }
        int w = width() / 2 * 2;
        int h = height() / 2 * 2;
        // The colours stand only at every second point.
        int x = Math.min(picture.width() - w, picture.width() * left / 1000) / 2 * 2;
        int y = Math.min(picture.height() - h, picture.height() * top / 1000) / 2 * 2;
        readers[at].prepare(x, y, w, h, mirror, width, height);
        return readers[at];
    }
}
