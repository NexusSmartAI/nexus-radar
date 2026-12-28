/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.Zone;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.Track;
import com.hadesvault.radar.core.source.Place;

/**
 * People, animals and vehicles close to the slow car. Vehicles around a standing car, for example in a queue, give only
 * a silent notice as long as they do not come nearer.
 */
final class CloseObjects implements Feature {
    @Override
    public FeatureId id() {
        return FeatureId.CLOSE_OBJECTS;
    }

    @Override
    public void look(Sight s, Hints out) {
        if (s.objects == null) return;
        Zone zone = s.source.zone();
        boolean standing = s.motion.known() && s.motion.kmh <= Thresholds.STANDING_MAX;
        for (int i = 0; i < s.objects.count; i++) {
            Track t = s.objects.tracks[i];
            AlertLevel level = s.source.place == Place.TOP ? fromAbove(t) : AlertRules.level(t, zone);
            if (standing && t.kind.group == Kind.Group.VEHICLE && t.growth < Thresholds.SLOW_GROWTH
                    && level != AlertLevel.NONE) level = AlertLevel.NOTICE;
            t.raise(level);
            if (level != AlertLevel.NONE) out.add(level, t.kind, t.id);
        }
    }

    /** In a view from above all things are near, and their size says nothing about the distance. */
    private static AlertLevel fromAbove(Track t) {
        // The drawn own car in the middle can look like a vehicle too.
        boolean own = t.kind.group == Kind.Group.VEHICLE && t.left < 0.5f && t.right > 0.5f && t.top < 0.5f && t.bottom > 0.5f;
        if (!t.confirmed || own) return AlertLevel.NONE;
        return t.kind.vulnerable ? AlertLevel.WARNING : AlertLevel.NOTICE;
    }
}
