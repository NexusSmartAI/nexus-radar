/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

/** Follows objects from frame to frame, so that a single false frame has no effect. No allocation after the start. */
public final class Tracker {
    public static final int MAX = 32;
    /** An object that was seen often enough may be missing at least this long; longer when the detection is slow. */
    public static final long KEEP_MS = 700;
    private static final int HITS = 3;
    /** With slow detection two hits are enough if they are this far apart. */
    private static final long SLOW_CONFIRM_MS = 400;
    private static final float MIN_OVERLAP = 0.2f;

    public final Track[] tracks = new Track[MAX];
    public int count;
    private final boolean[] used = new boolean[PostProcess.MAX];
    private int nextId = 1;

    public Tracker() {
        for (int i = 0; i < MAX; i++) tracks[i] = new Track();
    }

    /** After a longer gap in the detection old tracks say nothing about the new picture. */
    public static long gapMs(long keepMs) {
        return Math.max(2 * KEEP_MS, keepMs);
    }

    /**
     * @param keepMs how long a confirmed object may be missing. It must be longer than the normal time between two looks,
     *               otherwise nothing is ever seen twice and so nothing is ever shown
     */
    public void update(PostProcess in, long now, long keepMs) {
        for (int i = count - 1; i >= 0; i--) {
            tracks[i].matched = false;
            if (now - tracks[i].lastMs > gapMs(keepMs)) remove(i);
        }
        for (int i = 0; i < in.count; i++) used[i] = false;
        match(in, now);
        for (int i = count - 1; i >= 0; i--) {
            Track t = tracks[i];
            if (t.matched) {
                t.confirmed |= t.hits >= HITS || t.hits >= 2 && t.lastMs - t.firstMs >= SLOW_CONFIRM_MS;
            } else if (!t.confirmed || now - t.lastMs > keepMs) {
                remove(i);
            }
        }
        for (int i = 0; i < in.count && count < MAX; i++) {
            if (!used[i]) tracks[count++].begin(nextId++, in.kinds[i], in.found[i], now);
        }
    }

    public void clear() {
        count = 0;
    }

    /** Takes the best pair first, until no pair fits. */
    private void match(PostProcess in, long now) {
        while (true) {
            float best = 0;
            int bestTrack = -1;
            int bestFound = -1;
            for (int t = 0; t < count; t++) {
                if (tracks[t].matched) continue;
                for (int d = 0; d < in.count; d++) {
                    if (used[d] || in.kinds[d].group != tracks[t].kind.group) continue;
                    float fit = fit(tracks[t], in.found[d]);
                    if (fit > best) {
                        best = fit;
                        bestTrack = t;
                        bestFound = d;
                    }
                }
            }
            if (bestTrack < 0) return;
            used[bestFound] = true;
            tracks[bestTrack].follow(in.kinds[bestFound], in.found[bestFound], now);
        }
    }

    /** 0: not the same object. Overlapping boxes come first, then near boxes of about the same size. */
    private static float fit(Track t, Detection d) {
        float overlap = PostProcess.overlap(t.left, t.top, t.right, t.bottom, d.left, d.top, d.right, d.bottom);
        if (overlap >= MIN_OVERLAP) return 1 + overlap;
        float w = d.right - d.left;
        float h = d.bottom - d.top;
        float ratio = (w * h) / (t.width() * t.height());
        if (!(ratio > 0.4f && ratio < 2.5f)) return 0;
        float dx = Math.abs((d.left + d.right) - (t.left + t.right)) / (w + t.width());
        float dy = Math.abs((d.top + d.bottom) - (t.top + t.bottom)) / (h + t.height());
        // 1 means that the boxes only just touch.
        return Math.max(0, 1 - Math.max(dx, dy));
    }

    private void remove(int i) {
        Track gone = tracks[i];
        tracks[i] = tracks[--count];
        tracks[count] = gone;
    }
}
