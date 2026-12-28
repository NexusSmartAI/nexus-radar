/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.detect.Track;
import com.hadesvault.radar.core.detect.Tracker;

/**
 * How fast the background moves sideways, because the own car turns. It compares the average brightness of the picture
 * columns with the picture before and leaves out columns with followed objects.
 */
final class SideShift {
    private static final int W = Sight.GREY_W;
    private static final int MAX = 40;
    private static final int SMOOTH = 12;
    private static final long MAX_GAP_MS = 1000;
    /** Smallest average detail in the columns; an even wall shows no movement. */
    private static final float MIN_DETAIL = 1.5f;

    private float[] now = new float[W];
    private float[] before = new float[W];
    private boolean[] use = new boolean[W];
    private boolean[] usedBefore = new boolean[W];
    private final float[] sum = new float[W + 1];
    private long lastMs = Long.MIN_VALUE;

    /** @return picture widths per second, to the right positive; 0 when it cannot be told */
    float look(byte[] grey, Tracker objects, long ms) {
        float[] f = before;
        before = now;
        now = f;
        boolean[] u = usedBefore;
        usedBefore = use;
        use = u;
        profile(grey, objects);
        long gap = lastMs == Long.MIN_VALUE ? 0 : ms - lastMs;
        lastMs = ms;
        if (gap <= 0 || gap > MAX_GAP_MS) return 0;
        return best() * 1000f / gap / W;
    }

    private void profile(byte[] grey, Tracker objects) {
        int from = Sight.GREY_H / 5;
        int to = Sight.GREY_H * 3 / 5;
        for (int x = 0; x < W; x++) {
            int all = 0;
            for (int y = from; y < to; y++) all += grey[y * W + x] & 0xFF;
            sum[x + 1] = sum[x] + (float) all / (to - from);
            use[x] = true;
        }
        for (int x = 0; x < W; x++) {
            int a = Math.max(0, x - SMOOTH);
            int b = Math.min(W, x + SMOOTH + 1);
            now[x] = sum[x + 1] - sum[x] - (sum[b] - sum[a]) / (b - a);
        }
        for (int i = 0; i < objects.count; i++) {
            Track t = objects.tracks[i];
            int a = Math.max(0, (int) (t.left * W) - SMOOTH / 2);
            int b = Math.min(W, (int) (t.right * W) + SMOOTH / 2);
            for (int x = a; x < b; x++) use[x] = false;
        }
    }

    private int best() {
        int best = 0;
        float least = Float.MAX_VALUE;
        float detail = 0;
        for (int step = 0; step <= 2 * MAX; step++) {
            // 0, 1, -1, 2, -2 ...: with equal results the smaller movement wins.
            int d = (step + 1) / 2 * (step % 2 == 0 ? -1 : 1);
            float off = 0;
            float size = 0;
            int n = 0;
            for (int x = Math.max(0, d); x < Math.min(W, W + d); x++) {
                if (!use[x] || !usedBefore[x - d]) continue;
                off += Math.abs(now[x] - before[x - d]);
                size += Math.abs(now[x]);
                n++;
            }
            if (n < W * 3 / 10) continue;
            if (off / n < least) {
                least = off / n;
                best = d;
                detail = size / n;
            }
        }
        return detail >= MIN_DETAIL && least < 0.5f * detail ? best : 0;
    }
}
