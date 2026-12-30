/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

/**
 * How big and how often a picture is read out for the screen. The memory of the decoder is read point by point, and the
 * graphics chip makes it bigger or smaller for nothing. So only whole parts of the size are used, at most the real one.
 */
final class ReadPlan {
    /** At most a quarter of one processor core for each picture on the page. */
    private static final int SHARE = 4;
    /** Also a slow player shows some pictures in a second. */
    static final long LONGEST_MS = 400;

    private final long least;
    private long nextMs = Long.MIN_VALUE;

    /** @param least time between two pictures, in ms */
    ReadPlan(long least) {
        this.least = least;
    }

    boolean due(long now) {
        return now >= nextMs;
    }

    void done(long startMs, long endMs) {
        nextMs = startMs + Math.max(least, Math.min(LONGEST_MS, (endMs - startMs) * SHARE));
    }

    /**
     * The real size divided by 1, 2, 3 and so on: the smallest one that fills nearly the room.
     *
     * @return width in the high and height in the low half; 0 without room
     */
    static long size(int width, int height, int roomW, int roomH) {
        if (width < 1 || height < 1 || roomW < 1 || roomH < 1) return 0;
        float scale = Math.max((float) width / roomW, (float) height / roomH);
        int part = Math.max(1, (int) (scale + 0.25f));
        return (long) Math.max(1, width / part) << 32 | Math.max(1, height / part);
    }
}
