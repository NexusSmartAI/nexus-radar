/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.Zone;
import com.hadesvault.radar.core.detect.Track;

import java.util.HashMap;
import java.util.Map;

/**
 * Something that moves sideways towards the way of the reversing car. When the car turns, everything moves sideways; this
 * common movement is subtracted. Standing things beside the way move outwards while reversing and do not count.
 */
final class CrossTraffic implements Feature {
    private final TrackMemory memory = new TrackMemory();
    private final Map<String, SideShift> shifts = new HashMap<>();

    @Override
    public FeatureId id() {
        return FeatureId.CROSS_TRAFFIC;
    }

    @Override
    public void look(Sight s, Hints out) {
        if (s.objects == null) return;
        float turning = s.grey == null ? 0
                : shifts.computeIfAbsent(s.source.id, k -> new SideShift()).look(s.grey, s.objects, s.now);
        Zone zone = s.source.zone();
        for (int i = 0; i < s.objects.count; i++) {
            Track t = s.objects.tracks[i];
            TrackMemory.Entry m = memory.of(s.source.id, t, s.keepMs);
            AlertLevel level = t.confirmed && t.kind.moves() ? level(t, m.speed(), turning, zone) : AlertLevel.NONE;
            if (!m.lasts(level != AlertLevel.NONE, s.now, Thresholds.CROSS_HOLD_MS)) continue;
            t.raise(id(), level);
            out.add(level, t.kind, t.id);
        }
    }

    static AlertLevel level(Track t, float seen, float turning, Zone zone) {
        float speed = seen - turning;
        float size = Boxes.size(t);
        // The movement in the picture must be real too; the subtraction alone must not make something move.
        if (Math.abs(speed) < Thresholds.CROSS_MIN_SPEED || seen * speed <= 0 || size < Thresholds.CROSS_MIN_SIZE
                || t.bottom < zone.top) return AlertLevel.NONE;
        float way = speed > 0 ? zone.leftAt(t.bottom) - t.right : t.left - zone.rightAt(t.bottom);
        if (way < 0) {
            // It is in the zone, or it is already leaving on the other side.
            boolean gone = speed > 0 ? t.left >= zone.rightAt(t.bottom) : t.right <= zone.leftAt(t.bottom);
            if (gone) return AlertLevel.NONE;
            way = 0;
        }
        float seconds = way / Math.abs(speed);
        if (seconds > Thresholds.CROSS_WARNING_S) return AlertLevel.NONE;
        return seconds <= Thresholds.CROSS_DANGER_S && size >= Thresholds.MEDIUM ? AlertLevel.DANGER : AlertLevel.WARNING;
    }

    @Override
    public void reset(String sourceId) {
        memory.reset(sourceId);
        shifts.remove(sourceId);
    }
}
