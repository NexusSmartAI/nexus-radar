/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

/**
 * Tells at once that something changes in a picture that otherwise stands still, so that the detector looks there next.
 * It is only a hint for the order: it reports nothing, and in a moving car it stays silent. One object per source; worker
 * thread only.
 */
public final class Stir {
    private static final int STEP = 8;
    private static final int W = Sight.GREY_W / STEP;
    private static final int H = Sight.GREY_H / STEP;
    private static final int CHANGE = 14;
    private static final int LEAST = 4;
    /** With more, the whole picture changes: the car moves, or the light. */
    private static final float MOST = 0.35f;
    private static final long GAP_MS = 1000;

    private final short[] last = new short[W * H];
    private long lastMs = Long.MIN_VALUE / 2;

    public boolean look(byte[] grey, long now) {
        boolean compare = now - lastMs <= GAP_MS;
        lastMs = now;
        int changed = 0;
        for (int y = 0, i = 0; y < H; y++) {
            for (int x = 0; x < W; x++, i++) {
                int sum = 0;
                // Every second point is enough.
                for (int j = 0; j < STEP; j += 2) {
                    int at = (y * STEP + j) * Sight.GREY_W + x * STEP;
                    sum += (grey[at] & 0xFF) + (grey[at + 2] & 0xFF) + (grey[at + 4] & 0xFF) + (grey[at + 6] & 0xFF);
                }
                short v = (short) (sum / 16);
                if (compare && Math.abs(v - last[i]) >= CHANGE) changed++;
                last[i] = v;
            }
        }
        return changed >= LEAST && changed <= MOST * W * H;
    }
}
