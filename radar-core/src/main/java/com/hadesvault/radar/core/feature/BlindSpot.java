/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.Zone;
import com.hadesvault.radar.core.detect.Track;

/**
 * A vehicle that stays beside the driving car. Only a silent notice: Radar does not know the indicator, and in dense
 * traffic there is nearly always somebody. Parked and oncoming vehicles pass too quickly to count.
 */
final class BlindSpot implements Feature {
    private final TrackMemory memory = new TrackMemory();

    @Override
    public FeatureId id() {
        return FeatureId.BLIND_SPOT;
    }

    @Override
    public void look(Sight s, Hints out) {
        if (s.objects == null) return;
        Zone zone = s.source.zone();
        for (int i = 0; i < s.objects.count; i++) {
            Track t = s.objects.tracks[i];
            TrackMemory.Entry m = memory.of(s.source.id, t, s.keepMs);
            boolean beside = t.confirmed && Boxes.rolls(t) && Boxes.size(t) >= Thresholds.MEDIUM
                    && zone.holds(t.left, t.right, t.bottom) && Math.abs(m.speed()) <= Thresholds.BESIDE_MAX_SPEED;
            if (!m.lasts(beside, s.now, Thresholds.BESIDE_HOLD_MS)) continue;
            t.raise(id(), AlertLevel.NOTICE);
            out.add(AlertLevel.NOTICE, null, t.id);
        }
    }

    @Override
    public void reset(String sourceId) {
        memory.reset(sourceId);
    }
}
