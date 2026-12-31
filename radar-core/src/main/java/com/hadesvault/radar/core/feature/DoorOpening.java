/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.detect.Track;

/**
 * A vehicle or bicycle that comes nearer while the car stands. Radar does not know the doors. Traffic also passes at
 * every red light, so there is a tone only after the driver has chosen "parking"; otherwise only a silent notice, and for a
 * vehicle that only moves up in the queue none. A motorcycle is often taken for a vehicle, but it comes faster.
 */
final class DoorOpening implements Feature {
    private final TrackMemory memory = new TrackMemory();

    @Override
    public FeatureId id() {
        return FeatureId.DOOR_OPENING;
    }

    @Override
    public void look(Sight s, Hints out) {
        if (s.objects == null) return;
        boolean parking = s.motion.choice == Motion.Choice.PARKING;
        for (int i = 0; i < s.objects.count; i++) {
            Track t = s.objects.tracks[i];
            float size = Boxes.size(t);
            boolean comes = t.confirmed && Boxes.rolls(t) && size >= Thresholds.DOOR_MIN_SIZE
                    && t.growth >= (parking || t.kind.vulnerable ? Thresholds.DOOR_MIN_GROWTH : Thresholds.SLOW_GROWTH);
            if (!memory.of(s.source.id, t, s.keepMs).lasts(comes, s.now, Thresholds.DOOR_HOLD_MS)) continue;
            AlertLevel level = !parking ? AlertLevel.NOTICE
                    : t.growth >= Thresholds.FAST_GROWTH && size >= Thresholds.MEDIUM ? AlertLevel.DANGER : AlertLevel.WARNING;
            t.raise(id(), level);
            out.add(level, t.kind, t.id);
        }
    }

    @Override
    public void reset(String sourceId) {
        memory.reset(sourceId);
    }
}
