/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import com.hadesvault.radar.core.MemoryCare;
import com.hadesvault.radar.core.source.Geometry;
import com.hadesvault.radar.core.source.PictureSink;
import com.hadesvault.radar.core.source.RawFrame;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/** Keeps the newest picture of the wanted views for one surface, at a low rate. An old picture is never handed out. */
final class Pictures implements PictureSink {
    static final long TOO_OLD_MS = 1500;
    /** Few fixed widths, because each camera keeps its conversion tables only for a few sizes. */
    private static final int[] WIDTHS = {160, 240, 320, 480, 640};

    interface Reader {
        void read(int[] pixels, int width, int height);
    }

    private static final class Slot {
        int[] pixels = {};
        int width;
        int height;
        long tookMs;
        boolean filled;
    }

    private static final class Wanted {
        final Map<String, Slot> slots;
        final int width;
        final int height;

        Wanted(Map<String, Slot> slots, int width, int height) {
            this.slots = slots;
            this.width = width;
            this.height = height;
        }
    }

    private final long intervalMs;
    private final LongSupplier clock;
    private final Runnable arrived;
    private volatile Wanted wanted = new Wanted(Collections.emptyMap(), 0, 0);

    /** @param arrived called on the thread of the source */
    Pictures(long intervalMs, LongSupplier clock, Runnable arrived) {
        this.intervalMs = intervalMs;
        this.clock = clock;
        this.arrived = arrived;
    }

    /** One thread. @param width room for each view */
    void want(List<String> ids, int width, int height) {
        Wanted old = wanted;
        if (old.width == width && old.height == height && old.slots.size() == ids.size()
                && old.slots.keySet().containsAll(ids)) return;
        Map<String, Slot> slots = new HashMap<>();
        for (String id : ids) {
            Slot s = old.slots.get(id);
            slots.put(id, s == null ? new Slot() : s);
        }
        wanted = new Wanted(slots, width, height);
    }

    @Override
    public void onPicture(String id, RawFrame frame) {
        Wanted now = wanted;
        Slot s = now.slots.get(id);
        if (s == null) return;
        long size = size(frame.width(), frame.height(), now.width / MemoryCare.part(), now.height / MemoryCare.part());
        if (size == 0) return;
        synchronized (s) {
            long ms = clock.getAsLong();
            if (s.filled && ms - s.tookMs < intervalMs) return;
            int w = (int) (size >> 32);
            int h = (int) size;
            s.filled = false; // Half a picture must not be shown if reading fails.
            if (s.pixels.length != w * h) s.pixels = new int[w * h];
            frame.argb(s.pixels, w, h);
            s.width = w;
            s.height = h;
            s.tookMs = ms;
            s.filled = true;
        }
        arrived.run();
    }

    /** @return false when there is no fresh picture; then nothing was read */
    boolean read(String id, Reader to) {
        Slot s = wanted.slots.get(id);
        if (s == null) return false;
        synchronized (s) {
            if (!s.filled || clock.getAsLong() - s.tookMs > Math.max(TOO_OLD_MS, 2 * intervalMs)) return false;
            to.read(s.pixels, s.width, s.height);
            return true;
        }
    }

    /** Smallest fixed width that fills the room, packed as width in the high and height in the low half; 0 for none. */
    static long size(int frameWidth, int frameHeight, int roomWidth, int roomHeight) {
        long fit = Geometry.fit(frameWidth, frameHeight, roomWidth, roomHeight);
        if (fit == 0) return 0;
        int w = WIDTHS[WIDTHS.length - 1];
        for (int i = WIDTHS.length - 1; i >= 0 && WIDTHS[i] >= fit >> 32; i--) w = WIDTHS[i];
        long h = Math.max(1, Math.min(1280, (long) w * frameHeight / frameWidth));
        return (long) w << 32 | h;
    }
}
