/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.Zone;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.Track;

import java.util.EnumSet;
import java.util.Set;

/**
 * Cone, pole or kerb stone on the way of the slow car; experimental. It works only with a model that has such classes. With
 * any other it is shown as "not in this version", and never as working.
 */
final class LowObstacle implements Feature {
    private final Set<Kind> kinds;
    private final TrackMemory memory = new TrackMemory();

    /** @param kinds what counts as a low obstacle */
    LowObstacle(Set<Kind> kinds) {
        this.kinds = kinds;
    }

    /**
     * What stands low in the way. A plain "Object" is not one of them: it has no name because the model is not sure, so it is
     * drawn but never warned about. The present model knows none of these, see {@link FeatureGate.Facts#noLowThings}.
     */
    static Set<Kind> known() {
        return EnumSet.of(Kind.CONE, Kind.POLE, Kind.KERB, Kind.BARRIER, Kind.POTHOLE);
    }

    @Override
    public FeatureId id() {
        return FeatureId.LOW_OBSTACLE;
    }

    @Override
    public void look(Sight s, Hints out) {
        if (s.objects == null) return;
        Zone zone = s.source.zone();
        for (int i = 0; i < s.objects.count; i++) {
            Track t = s.objects.tracks[i];
            boolean there = t.confirmed && kinds.contains(t.kind) && zone.holds(t.left, t.right, t.bottom);
            if (!memory.of(s.source.id, t, s.keepMs).lasts(there, s.now, Thresholds.LOW_HOLD_MS)) continue;
            AlertLevel level = t.bottom >= Thresholds.LOW_NEAR_ROW ? AlertLevel.WARNING : AlertLevel.NOTICE;
            t.raise(id(), level);
            out.add(level, t.kind, t.id);
        }
    }

    @Override
    public void reset(String sourceId) {
        memory.reset(sourceId);
    }
}
