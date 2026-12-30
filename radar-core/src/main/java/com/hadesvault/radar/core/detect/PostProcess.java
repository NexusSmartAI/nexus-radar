/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

/** Cleans the raw answers: only known classes, sure enough, sane boxes, one box for each object, and a word for it that can be believed. */
public final class PostProcess {
    public static final int MAX = 32;
    /** Most models give many boxes for one object, so far more are looked at than are kept. */
    public static final int MAX_RAW = 300;
    /** Two boxes of one group that share this much are the same object. */
    public static final float SAME = 0.55f;
    /** Another group is as good an answer for the same box when it has at least this share of the score. */
    private static final float AS_GOOD = 0.7f;
    /** So much of a person is inside of the box of his two-wheeler. */
    private static final float RIDES = 0.5f;
    /** Something without a name is only of use where nothing else was found. */
    private static final float APART = 0.3f;
    private static final float MIN_SIDE = 0.01f;
    /** Where the box of a weakly seen two-wheeler must be, as shares of the width and the height of its rider. */
    private static final float ASIDE = 0.3f, LOWER = 0.35f, COVERS = 0.4f, LEAST_HIGH = 0.3f, MOST_WIDE = 4;

    /** The result of the last call, best score first. */
    public final Detection[] found = new Detection[MAX];
    public final Kind[] kinds = new Kind[MAX];
    public int count;
    private final Detection[] sorted = new Detection[MAX_RAW];
    private final Kind[] sortedKinds = new Kind[MAX_RAW];
    private int sortedCount;

    /** For a picture that was not made straight and is as wide as high. */
    public void run(Detection[] raw, int rawCount, LabelMap labels, float minScore) {
        run(raw, rawCount, labels, minScore, null, 1);
    }

    /**
     * Sorts references into {@link #found}; the raw objects stay owned by the caller.
     *
     * @param view   how the picture was made straight, or null
     * @param aspect its width compared with its height
     */
    public void run(Detection[] raw, int rawCount, LabelMap labels, float minScore, WideView view, float aspect) {
        sortedCount = 0;
        int n = Math.max(0, Math.min(rawCount, raw.length));
        for (int i = 0; i < n; i++) {
            Detection d = raw[i];
            Kind kind = d.kind != null ? d.kind : labels.kind(d.label);
            // Written so that NaN fails.
            if (kind == null || !(d.score >= minScore && d.score <= 1.001f)) continue;
            if (!clean(d)) continue;
            d.doubt = kind.doubt;
            insert(d, kind);
        }
        count = 0;
        removeDoubles(false);
        removeRiders();
        nameRiders();
        removeDoubles(true);
        if (labels.knowsTheRoads) return;
        for (int i = count - 1; i >= 0; i--) {
            found[i].odd = kinds[i].group == Kind.Group.ANIMAL && labels.odd(found[i].label);
            kinds[i] = SizeProof.check(kinds[i], found[i], view, aspect);
            if (kinds[i] == null) remove(i);
        }
    }

    public boolean has(Kind kind) {
        for (int i = 0; i < count; i++) if (kinds[i] == kind) return true;
        return false;
    }

    /** Leaves out one of {@link #found}; the order of the others stays. */
    public void remove(int at) {
        count--;
        for (int i = at; i < count; i++) {
            found[i] = found[i + 1];
            kinds[i] = kinds[i + 1];
        }
    }

    private static boolean clean(Detection d) {
        if (Float.isNaN(d.left + d.top + d.right + d.bottom)) return false;
        d.left = clamp(d.left);
        d.top = clamp(d.top);
        d.right = clamp(d.right);
        d.bottom = clamp(d.bottom);
        return d.right - d.left >= MIN_SIDE && d.bottom - d.top >= MIN_SIDE;
    }

    private void insert(Detection d, Kind kind) {
        int at = sortedCount;
        while (at > 0 && sorted[at - 1].score < d.score) at--;
        if (at >= MAX_RAW) return;
        int last = Math.min(sortedCount, MAX_RAW - 1);
        for (int i = last; i > at; i--) {
            sorted[i] = sorted[i - 1];
            sortedKinds[i] = sortedKinds[i - 1];
        }
        sorted[at] = d;
        sortedKinds[at] = kind;
        sortedCount = last + 1;
    }

    /** @param objects first all others, then those without a name */
    private void removeDoubles(boolean objects) {
        for (int i = 0; i < sortedCount && count < MAX; i++) {
            Kind kind = sortedKinds[i];
            if ((kind == Kind.OBJECT) != objects) continue;
            Detection d = sorted[i];
            boolean same = false;
            for (int k = 0; k < count && !same; k++) same = objects ? overlap(d, found[k]) > APART : same(k, kind, d);
            if (same) continue;
            found[count] = d;
            kinds[count++] = kind;
        }
    }

    private boolean same(int k, Kind kind, Detection d) {
        Kind known = kinds[k];
        boolean mixed = known.rolls() && kind.rolls() && known.group != kind.group;
        if (known.group != kind.group && !mixed || overlap(d, found[k]) <= SAME) return false;
        // Two answers for one thing, both as good: nobody knows which one is right.
        if (mixed && d.score >= AS_GOOD * found[k].score) kinds[k] = Kind.VEHICLE_OR_CYCLE;
        return true;
    }

    /** A person on a two-wheeler is one thing with it. */
    private void removeRiders() {
        for (int i = count - 1; i >= 0; i--) {
            boolean rides = false;
            for (int k = 0; k < count && !rides && kinds[i] == Kind.PERSON; k++) {
                rides = (kinds[k].group == Kind.Group.CYCLE || kinds[k] == Kind.VEHICLE_OR_CYCLE) && rides(found[i], found[k]);
                // Or somebody who was surely seen would be lost with a two-wheeler that was not.
                if (rides) found[k].score = Math.max(found[k].score, found[i].score);
            }
            if (rides) remove(i);
        }
    }

    /**
     * Seen from before or behind, a rider hides his two-wheeler: the model is sure of the person and sees only a trace of the
     * rest. The mark stays where the person is, so somebody who only stands beside a parked one loses nothing but his name.
     */
    private void nameRiders() {
        for (int i = 0; i < count; i++) {
            if (kinds[i] != Kind.PERSON || found[i].cycle == null) continue;
            kinds[i] = found[i].cycle;
            found[i].rider = true;
        }
    }

    /** Whether the box of a two-wheeler is at the lower part of a person. Rougher than {@link #rides}, for weak answers. */
    static boolean sits(Detection person, Detection cycle) {
        float left = clamp(person.left);
        float right = clamp(person.right);
        float w = right - left;
        float h = clamp(person.bottom) - clamp(person.top);
        float middle = (cycle.left + cycle.right) / 2;
        return middle > left - ASIDE * w && middle < right + ASIDE * w
                && Math.abs(cycle.bottom - clamp(person.bottom)) < LOWER * h
                && Math.min(right, cycle.right) - Math.max(left, cycle.left) > COVERS * w
                && cycle.bottom - cycle.top > LEAST_HIGH * h && cycle.right - cycle.left < MOST_WIDE * w;
    }

    private static boolean rides(Detection person, Detection cycle) {
        float middle = (person.left + person.right) / 2;
        float w = Math.min(person.right, cycle.right) - Math.max(person.left, cycle.left);
        float h = Math.min(person.bottom, cycle.bottom) - Math.max(person.top, cycle.top);
        // Who stands before it reaches further down.
        return middle > cycle.left && middle < cycle.right && w > 0 && h > 0
                && person.bottom <= cycle.bottom + 0.1f * (cycle.bottom - cycle.top)
                && w * h >= RIDES * (person.right - person.left) * (person.bottom - person.top);
    }

    private static float overlap(Detection a, Detection b) {
        return overlap(a.left, a.top, a.right, a.bottom, b.left, b.top, b.right, b.bottom);
    }

    /** Shared area divided by the area of both together. */
    public static float overlap(float l1, float t1, float r1, float b1, float l2, float t2, float r2, float b2) {
        float w = Math.min(r1, r2) - Math.max(l1, l2);
        float h = Math.min(b1, b2) - Math.max(t1, t2);
        if (w <= 0 || h <= 0) return 0;
        float shared = w * h;
        return shared / ((r1 - l1) * (b1 - t1) + (r2 - l2) * (b2 - t2) - shared);
    }

    public static float clamp(float v) {
        return v < 0 ? 0 : Math.min(v, 1);
    }
}
