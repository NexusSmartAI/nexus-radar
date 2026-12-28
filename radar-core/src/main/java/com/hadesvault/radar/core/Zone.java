/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

/** The watched part of the picture: a shape that gets narrower to the top, like a road. Values are shares, 0 to 1. */
public final class Zone {
    /** Width at the upper edge compared with the lower edge. */
    public static final float TOP_SHARE = 0.5f;

    public final float center;
    public final float width;
    public final float top;

    public Zone(float center, float width, float top) {
        this.center = center;
        this.width = width;
        this.top = top;
    }

    public float leftAt(float y) {
        return center - halfAt(y);
    }

    public float rightAt(float y) {
        return center + halfAt(y);
    }

    private float halfAt(float y) {
        float down = top >= 1 ? 1 : Math.max(0, Math.min(1, (y - top) / (1 - top)));
        return width / 2 * (TOP_SHARE + (1 - TOP_SHARE) * down);
    }

    /** Whether something with this box stands in the zone. Its lower edge is where it touches the ground. */
    public boolean holds(float left, float right, float bottom) {
        if (bottom < top) return false;
        float zoneLeft = Math.max(0, leftAt(bottom));
        float zoneRight = Math.min(1, rightAt(bottom));
        float shared = Math.min(right, zoneRight) - Math.max(left, zoneLeft);
        // A quarter of the object, or a quarter of the zone for something very wide.
        return shared > 0 && shared >= 0.25f * Math.min(right - left, zoneRight - zoneLeft);
    }
}
