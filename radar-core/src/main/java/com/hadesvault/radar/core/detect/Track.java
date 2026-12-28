/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import com.hadesvault.radar.core.feature.AlertLevel;

/** One object followed over several frames. Objects are reused. */
public final class Track {
    private static final float FAST_S = 0.2f;
    private static final float SLOW_S = 1f;
    private static final float FOLLOW = 0.65f;

    public int id;
    public Kind kind;
    public float score;
    public float left, top, right, bottom;
    public boolean confirmed;
    /** Speed of getting bigger: 0.5 means about 50 % more side length in a second. Negative when it goes away. */
    public float growth;
    public AlertLevel level = AlertLevel.NONE;

    public int hits;
    public long firstMs;
    public long lastMs;
    private float fast;
    private float slow;
    public boolean matched;

    public void begin(int id, Kind kind, Detection d, long now) {
        this.id = id;
        this.kind = kind;
        score = d.score;
        left = d.left;
        top = d.top;
        right = d.right;
        bottom = d.bottom;
        confirmed = false;
        growth = 0;
        level = AlertLevel.NONE;
        hits = 1;
        firstMs = now;
        lastMs = now;
        fast = slow = logSize(d);
        matched = true;
    }

    public void follow(Kind kind, Detection d, long now) {
        // The surer answer decides between, for example, car and truck.
        if (d.score >= score) this.kind = kind;
        score += (d.score - score) * 0.5f;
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
        hits++;
        lastMs = now;
        matched = true;
    }

    /** Features raise it; the highest one is drawn. */
    public void raise(AlertLevel to) {
        if (to.compareTo(level) > 0) level = to;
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
