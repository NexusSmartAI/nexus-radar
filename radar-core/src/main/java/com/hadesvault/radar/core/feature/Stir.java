/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

/**
 * Tells at once that something changes in a picture that otherwise stands still, so that the detector looks there next, and
 * whether the picture is still the same as the one that the detector has looked at last, so that another look would tell nothing
 * new. It is only a hint for the order: it reports nothing, and in a moving car it stays silent. One object per source; worker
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
    /** Compared with the last look much less counts as a change, and what comes slowly adds up. */
    private static final int LOOKED_CHANGE = 10, LOOKED_LEAST = 4;
    /** In the dark a person is hardly brighter than what is behind him, so the limits are lower; then the noise often counts too. */
    private static final int DARK = 50, DARK_CHANGE = 5, DARK_LEAST = 2;

    private final short[] last = new short[W * H];
    private long lastMs = Long.MIN_VALUE / 2;
    /** The picture of the last look of the detector. */
    private final short[] looked = new short[W * H];
    private boolean hasLooked;
    private boolean still;

    public boolean look(byte[] grey, long now) {
        boolean compare = now - lastMs <= GAP_MS;
        lastMs = now;
        int changed = 0;
        int bright = 0;
        int some = 0;
        int few = 0;
        for (int y = 0, i = 0; y < H; y++) {
            for (int x = 0; x < W; x++, i++) {
                short v = cell(grey, x, y);
                if (compare && Math.abs(v - last[i]) >= CHANGE) changed++;
                last[i] = v;
                bright += v;
                int since = Math.abs(v - looked[i]);
                if (since >= LOOKED_CHANGE) some++;
                if (since >= DARK_CHANGE) few++;
            }
        }
        boolean dark = bright < DARK * W * H;
        still = hasLooked && (dark ? few < DARK_LEAST : some < LOOKED_LEAST);
        return changed >= LEAST && changed <= MOST * W * H;
    }

    /** The detector has looked at this picture. */
    public void looked(byte[] grey) {
        for (int y = 0, i = 0; y < H; y++) for (int x = 0; x < W; x++, i++) looked[i] = cell(grey, x, y);
        hasLooked = true;
        still = false;
    }

    /** At the last {@link #look} nothing had changed since the last {@link #looked}. */
    public boolean still() {
        return still;
    }

    private static short cell(byte[] grey, int x, int y) {
        int sum = 0;
        // Every second point is enough.
        for (int j = 0; j < STEP; j += 2) {
            int at = (y * STEP + j) * Sight.GREY_W + x * STEP;
            sum += (grey[at] & 0xFF) + (grey[at + 2] & 0xFF) + (grey[at + 4] & 0xFF) + (grey[at + 6] & 0xFF);
        }
        return (short) (sum / 16);
    }
}
