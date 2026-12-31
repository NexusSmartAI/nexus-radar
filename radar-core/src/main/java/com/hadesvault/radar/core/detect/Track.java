/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.feature.FeatureId;

import java.util.Arrays;

/** One object followed over several frames. Objects are reused. */
public final class Track {
    private static final float FAST_S = 0.2f;
    private static final float SLOW_S = 1f;
    private static final float FOLLOW = 0.65f;
    /** Boxes of a thing that stands still share so much, although the detector draws each one a bit differently. */
    private static final float STANDS = 0.5f;
    /**
     * After so long at one place an "elephant" or a "zebra" is only an object: it was a wall each time. A real one that
     * stands so still keeps its mark, only without the name of an animal.
     */
    static final long ODD_MS = 10_000;

    public int id;
    /** The word for it, voted over the looks. */
    public Kind kind;
    public float score;
    public float left, top, right, bottom;
    /** Seen twice, or near and sure: only then an alert may be about it. */
    public boolean confirmed;
    /** Sure enough to be drawn; that can be a look earlier than {@link #confirmed}. */
    public boolean shown;
    /** The picture at its place has changed, and nobody knows where it has gone. Until the detector sees it again. */
    public boolean lost;
    /** The newest picture shows it clearly at the same place as the one before. */
    public boolean still;
    /**
     * From the places in metres, NaN without one: free ground between it and the own car, seconds until both touch when nobody
     * changes his speed (infinite: they do not), and how hard one had to brake for that, in m/s2.
     */
    public float gap = Float.NaN, reach = Float.NaN, brake = Float.NaN;
    /** It is before or behind the own car, not beside it. */
    public boolean inWay;
    /** All cameras together take it for a person or a two-wheeler, whatever this one calls it. */
    public boolean unprotected;
    /** Speed of getting bigger: 0.5 means about 50 % more side length in a second. Negative when it goes away. */
    public float growth;
    /** Whether that is known at all: it needs two boxes of the same form. */
    public boolean grows;
    public AlertLevel level = AlertLevel.NONE;
    /** What each feature has raised it to. */
    private final AlertLevel[] levels = new AlertLevel[FeatureId.values().length];

    public int hits;
    public long firstMs;
    public long lastMs;
    private float fast;
    private float slow;
    /** Of the last look, see {@link Detection}. */
    final int[] best = new int[Detection.BEST];
    final float[] bestValues = new float[Detection.BEST];
    private final Name name = new Name();
    /** Group of the answers that gave the size of the box, and whether the last answer was of another one. */
    private Kind.Group shape;
    private boolean otherShape;
    /** Where it was at first, or after its last clear move, and when. */
    private float stoodLeft, stoodTop, stoodRight, stoodBottom;
    private long stoodMs;
    public boolean matched;

    public void begin(int id, Kind kind, Detection d, long now) {
        this.id = d.track = id;
        this.kind = name.begin(kind, d.rider);
        best(d);
        shape = shape(kind, d);
        stands(d, now);
        otherShape = false;
        score = d.score;
        left = d.left;
        top = d.top;
        right = d.right;
        bottom = d.bottom;
        confirmed = shown = lost = false;
        still = d.still;
        growth = 0;
        grows = false;
        noPlace();
        calm();
        hits = 1;
        firstMs = now;
        lastMs = now;
        fast = slow = logSize(d);
        matched = true;
    }

    public void follow(Kind kind, Detection d, long now) {
        d.track = id;
        this.kind = name.look(kind, d.notCar, d.notBig, d.rider);
        if (PostProcess.overlap(stoodLeft, stoodTop, stoodRight, stoodBottom, d.left, d.top, d.right, d.bottom) < STANDS) stands(d, now);
        else if (d.odd && now - stoodMs >= ODD_MS) this.kind = name.begin(Kind.OBJECT, false);
        best(d);
        score += (d.score - score) * 0.5f;
        hits++;
        lost = false;
        still = d.still;
        matched = true;
        Kind.Group seen = shape(kind, d);
        boolean other = shape != seen && !(rolls(seen) && rolls(shape));
        if (other && !otherShape) {
            // The box of a rider is not the box of his motorcycle: only its place counts, else it would seem to grow.
            otherShape = true;
            shift(((d.left + d.right) - (left + right)) / 2 * FOLLOW, ((d.top + d.bottom) - (top + bottom)) / 2 * FOLLOW, 1);
            lastMs = now;
            return;
        }
        otherShape = false;
        if (other) {
            shape = seen;
            fast = slow = logSize(d);
        }
        left += (d.left - left) * FOLLOW;
        top += (d.top - top) * FOLLOW;
        right += (d.right - right) * FOLLOW;
        bottom += (d.bottom - bottom) * FOLLOW;
        // For steady growth a smoothed value lags by growth * time constant, so two of them give the growth.
        float dt = Math.max(1, now - lastMs) / 1000f;
        float size = logSize(d);
        fast += (size - fast) * (1 - (float) Math.exp(-dt / FAST_S));
        slow += (size - slow) * (1 - (float) Math.exp(-dt / SLOW_S));
        growth = (fast - slow) / (SLOW_S - FAST_S);
        grows = !other;
        lastMs = now;
    }

    /** The box of a rider who was named after his two-wheeler is still that of a person, so it goes on to grow without a break. */
    private static Kind.Group shape(Kind kind, Detection d) {
        return d.rider ? Kind.Group.PERSON : kind.group;
    }

    private static boolean rolls(Kind.Group g) {
        return g == Kind.Group.CYCLE || g == Kind.Group.VEHICLE;
    }

    private void stands(Detection d, long now) {
        stoodLeft = d.left;
        stoodTop = d.top;
        stoodRight = d.right;
        stoodBottom = d.bottom;
        stoodMs = now;
    }

    private void best(Detection d) {
        System.arraycopy(d.best, 0, best, 0, best.length);
        System.arraycopy(d.bestValues, 0, bestValues, 0, bestValues.length);
    }

    /** It has moved with the picture since the last look. @param zoom so many times as big around its middle */
    void shift(float dx, float dy, float zoom) {
        float w = width() * (zoom - 1) / 2;
        float h = height() * (zoom - 1) / 2;
        left = PostProcess.clamp(left + dx - w);
        right = PostProcess.clamp(right + dx + w);
        top = PostProcess.clamp(top + dy - h);
        bottom = PostProcess.clamp(bottom + dy + h);
    }

    /** Features raise it; the highest one is drawn. */
    public void raise(FeatureId by, AlertLevel to) {
        if (to.compareTo(levels[by.ordinal()]) > 0) levels[by.ordinal()] = to;
        if (to.compareTo(level) > 0) level = to;
    }

    public void calm() {
        level = AlertLevel.NONE;
        Arrays.fill(levels, AlertLevel.NONE);
    }

    /** Nothing is known any more about its place in metres. */
    public void noPlace() {
        gap = reach = brake = Float.NaN;
        inWay = unprotected = false;
    }

    /** Takes back what this one has raised. @return true when another level is drawn now */
    boolean calm(FeatureId by) {
        AlertLevel before = level;
        levels[by.ordinal()] = level = AlertLevel.NONE;
        for (AlertLevel l : levels) if (l.compareTo(level) > 0) level = l;
        return level != before;
    }

    public float width() {
        return right - left;
    }

    public float height() {
        return bottom - top;
    }

    private static float logSize(Detection d) {
        return 0.5f * (float) Math.log((d.right - d.left) * (d.bottom - d.top));
    }
}
