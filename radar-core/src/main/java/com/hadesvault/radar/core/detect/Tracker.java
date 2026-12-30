/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import com.hadesvault.radar.core.feature.FeatureId;

/** Follows objects from frame to frame, so that a single false frame has no effect. No allocation after the start. */
public final class Tracker {
    public static final int MAX = 32;
    /** An object that was seen often enough may be missing at least this long; longer when the detection is slow. */
    public static final long KEEP_MS = 700;
    /** Two looks must agree. They are some tenths of a second apart, so something wrong that flickers does not get through. */
    private static final int HITS = 2;
    /** Something big that the detector is sure of is shown at once: it is near, and the next look may come late. */
    static final float SURE = 0.65f;
    static final float NEAR = 0.25f;
    /** So much surer than a new object must be, it is drawn at the first look: something that drives past is gone at the second. */
    static final float CLEAR = 0.05f;
    private static final float MIN_OVERLAP = 0.2f;
    /** Two groups are only one thing when the boxes are nearly the same. */
    private static final float SAME_PLACE = 0.45f;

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
     * @param start  score that a new object needs. Weaker answers only confirm that a known one is still there, so that it
     *               does not come and go when its score is near the limit
     */
    public void update(PostProcess in, long now, long keepMs, float start) {
        for (int i = count - 1; i >= 0; i--) {
            tracks[i].matched = false;
            if (now - tracks[i].lastMs > gapMs(keepMs)) remove(i);
        }
        for (int i = 0; i < in.count; i++) used[i] = false;
        match(in, now, start);
        for (int i = count - 1; i >= 0; i--) {
            Track t = tracks[i];
            if (t.matched) {
                t.confirmed |= t.hits >= HITS;
                t.shown |= t.confirmed;
            } else if (!t.confirmed || t.lost || now - t.lastMs > keepMs) {
                remove(i);
            }
        }
        for (int i = 0; i < in.count && count < MAX; i++) {
            Detection d = in.found[i];
            Kind kind = in.kinds[i];
            if (used[i] || d.score < start + d.doubt) continue;
            Track t = tracks[count++];
            t.begin(nextId++, kind, d, now);
            t.confirmed = kind.moves() && d.score >= SURE + d.doubt && t.height() * kind.sizeFactor >= NEAR;
            // Of the few "traffic lights" of the recordings none was one, so a sign always needs its second look.
            t.shown = t.confirmed || kind.group != Kind.Group.SIGN && d.score >= start + CLEAR + d.doubt;
        }
    }

    /** Without any look for so long nothing is known any more. @return true when something was forgotten */
    public boolean forget(long now, long oldMs) {
        int before = count;
        for (int i = count - 1; i >= 0; i--) {
            if (now - tracks[i].lastMs > oldMs) remove(i);
        }
        return count != before;
    }

    /** The alerts of this feature are over. @return true when the level of a thing has changed */
    public boolean calm(FeatureId by) {
        boolean any = false;
        for (int i = 0; i < count; i++) any |= tracks[i].calm(by);
        return any;
    }

    public void clear() {
        count = 0;
    }

    /** Takes the best pair first, until no pair fits. */
    private void match(PostProcess in, long now, float start) {
        while (true) {
            float best = 0;
            int bestTrack = -1;
            int bestFound = -1;
            for (int t = 0; t < count; t++) {
                if (tracks[t].matched) continue;
                for (int d = 0; d < in.count; d++) {
                    if (used[d]) continue;
                    float fit = fit(tracks[t], in.found[d], in.kinds[d]);
                    if (fit > best) {
                        best = fit;
                        bestTrack = t;
                        bestFound = d;
                    }
                }
            }
            if (bestTrack < 0) return;
            used[bestFound] = true;
            Detection d = in.found[bestFound];
            Kind kind = in.kinds[bestFound];
            // Too weak for the doubt about this name: it is still there, but that says nothing about what it is.
            if (kind.doubt > 0 && d.score < start + kind.doubt) kind = Kind.plain(kind.group);
            tracks[bestTrack].follow(kind, d, now);
        }
    }

    /** 0: not the same object. Overlapping boxes come first, then near boxes of about the same size, at last those of another group. */
    private static float fit(Track t, Detection d, Kind kind) {
        boolean group = kind.group == t.kind.group;
        if (!group && !canBe(t.kind, kind)) return 0;
        float overlap = PostProcess.overlap(t.left, t.top, t.right, t.bottom, d.left, d.top, d.right, d.bottom);
        if (!group) return overlap >= SAME_PLACE ? overlap / 1000 : 0;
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

    /** Whether both can be answers for one thing: a rider and his motorcycle, a three-wheeler, a dog that looks like a person. */
    private static boolean canBe(Kind a, Kind b) {
        if (a == Kind.OBJECT || b == Kind.OBJECT) return true;
        if (a.rolls() && b.rolls()) return true;
        Kind other = a == Kind.PERSON ? b : b == Kind.PERSON ? a : null;
        return other != null && (other.group == Kind.Group.CYCLE || other.group == Kind.Group.ANIMAL);
    }

    private void remove(int i) {
        Track gone = tracks[i];
        tracks[i] = tracks[--count];
        tracks[count] = gone;
    }
}
