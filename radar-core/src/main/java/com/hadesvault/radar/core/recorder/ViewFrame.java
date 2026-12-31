/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import com.hadesvault.radar.core.MemoryCare;
import com.hadesvault.radar.core.layout.ViewPart;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.RawFrame;
import com.hadesvault.radar.core.source.SourceConfig;

import java.util.Arrays;

/**
 * One of the views in the picture of the recorder. Thread of the recorder only.
 */
public final class ViewFrame implements RawFrame {
    /** So many sizes are kept ready: detection, search for movement, live page, panel, widget, window. */
    private static final int READERS = 8;

    /** In thousandths of the picture. */
    private final int partLeft, partTop, partRight, partBottom;
    /** In points of the present picture, all even. */
    private int left, top, width, height;
    private final PartReader[] readers = new PartReader[READERS];
    private final long[] sizes = new long[READERS];
    private int next;
    private int memoryRound = MemoryCare.round();
    private RecorderPicture picture;
    private boolean mirror;
    private boolean read;
    private boolean detected;
    private final Planes planes = new Part();

    /** One of the four views of the first player. */
    public ViewFrame(Place place) {
        this(SourceConfig.recorder(place));
    }

    public ViewFrame(SourceConfig c) {
        partLeft = c.partLeft;
        partTop = c.partTop;
        partRight = c.partRight;
        partBottom = c.partBottom;
    }

    /** It is the same part of the picture. */
    public boolean shows(SourceConfig c) {
        return partLeft == c.partLeft && partTop == c.partTop && partRight == c.partRight && partBottom == c.partBottom;
    }

    /** @param picture null when it is over */
    public void set(RecorderPicture picture, boolean mirror) {
        this.picture = picture;
        this.mirror = mirror;
        read = detected = false;
        if (picture != null) {
            left = ViewPart.edge(partLeft, picture.width()) / 2 * 2;
            top = ViewPart.edge(partTop, picture.height()) / 2 * 2;
            width = (ViewPart.edge(partRight, picture.width()) - left) / 2 * 2;
            height = (ViewPart.edge(partBottom, picture.height()) - top) / 2 * 2;
        }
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
        return width;
    }

    @Override
    public int height() {
        return height;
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

    @Override
    public Planes planes() {
        if (picture.yuv().tiles()) return null;
        read = detected = true;
        return planes;
    }

    /** The part of this view in the picture of the decoder. */
    private final class Part implements Planes {
        @Override
        public boolean mirrored() {
            return mirror;
        }

        @Override
        public boolean fullRange() {
            return picture.yuv().fullRange;
        }

        @Override
        public void luma(int row, int column, int count, byte[] out) {
            picture.yuv().luma(top + row, left + column, count, out);
        }

        @Override
        public void chroma(int row, int column, int count, byte[] outU, byte[] outV) {
            picture.yuv().chroma(top + row, left + column, count, outU, outV);
        }

        @Override
        public int step() {
            return picture.yuv().step();
        }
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
        readers[at].prepare(left, top, this.width, this.height, mirror, width, height);
        return readers[at];
    }
}
