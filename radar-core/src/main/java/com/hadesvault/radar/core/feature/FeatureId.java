/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import static com.hadesvault.radar.core.feature.Thresholds.ANY;

import com.hadesvault.radar.core.source.Place;

/**
 * All features of the specification, the most urgent first: with equal levels the earlier one wins.
 * The names are saved in the settings, so do not rename them.
 */
public enum FeatureId {
    CLOSE_OBJECTS(true, false, 0, Thresholds.SLOW_MAX, Place.OUTSIDE),
    CROSS_TRAFFIC(true, false, 0, Thresholds.REVERSE_MAX, Place.REAR),
    CLOSING_IN(true, false, Thresholds.CLOSING_MIN, ANY, Place.FRONT),
    DOOR_OPENING(true, false, 0, Thresholds.STANDING_MAX, Place.LEFT, Place.RIGHT, Place.REAR),
    BLIND_SPOT(true, false, Thresholds.BESIDE_MIN, ANY, Place.LEFT, Place.RIGHT),
    LOW_OBSTACLE(true, true, 0, Thresholds.REVERSE_MAX, Place.OUTSIDE),
    MOVED_NEAR(false, false, 0, Thresholds.STANDING_MAX, Place.OUTSIDE),
    LANE_LEAVING(false, false, Thresholds.LANE_MIN, ANY, Place.FRONT),
    TOO_CLOSE(true, false, Thresholds.GAP_MIN, ANY, Place.FRONT),
    AHEAD_DROVE_OFF(true, false, 0, Thresholds.STANDING_MAX, Place.FRONT),
    TIRED_DRIVER(true, true, Thresholds.DRIVER_MIN, ANY, Place.INSIDE),
    PICTURE_LOST(false, false, 0, ANY, Place.values()),
    LENS(false, false, 0, ANY, Place.values());

    /** Needs the trained detector; the others work with ordinary image processing. */
    public final boolean model;
    /** Off until the user switches it on. */
    public final boolean experimental;
    public final int minKmh;
    public final int maxKmh;
    private final Place[] places;

    FeatureId(boolean model, boolean experimental, int minKmh, int maxKmh, Place... places) {
        this.model = model;
        this.experimental = experimental;
        this.minKmh = minKmh;
        this.maxKmh = maxKmh;
        this.places = places;
    }

    public boolean uses(Place place) {
        for (Place p : places) {
            if (p == place) return true;
        }
        return false;
    }

    public boolean needsSpeed() {
        return minKmh > 0 || maxKmh < ANY;
    }
}
