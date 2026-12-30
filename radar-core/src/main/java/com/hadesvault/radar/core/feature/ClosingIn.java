/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.Zone;
import com.hadesvault.radar.core.detect.Track;

/**
 * Closing in fast on what is ahead. The growth of the box gives the time until it is reached. With the own speed this
 * gives the braking that would be needed. So ordinary braking for a queue stays silent.
 */
final class ClosingIn implements Feature {
    private final TrackMemory memory = new TrackMemory();

    @Override
    public FeatureId id() {
        return FeatureId.CLOSING_IN;
    }

    @Override
    public void look(Sight s, Hints out) {
        if (s.objects == null || !s.motion.known()) return;
        Zone zone = s.source.zone();
        for (int i = 0; i < s.objects.count; i++) {
            Track t = s.objects.tracks[i];
            TrackMemory.Entry m = memory.of(s.source.id, t, s.keepMs);
            AlertLevel level = t.confirmed && t.kind.moves() && Boxes.onTheWay(t, zone) && Boxes.size(t) >= Thresholds.CLOSING_MIN_SIZE
                    && straightAt(t, m) ? level(t, s.motion.kmh) : AlertLevel.NONE;
            if (!m.lasts(level != AlertLevel.NONE, s.now, Thresholds.CLOSING_HOLD_MS)) continue;
            t.raise(id(), level);
            out.add(level, t.kind, t.id);
        }
    }

    /** A thing that will be hit grows to both sides. One that will be passed moves away to one side. */
    private static boolean straightAt(Track t, TrackMemory.Entry m) {
        float play = 0.02f + 0.1f * t.width();
        return m.leftSpeed <= play && m.rightSpeed >= -play;
    }

    static AlertLevel level(Track t, float kmh) {
        if (t.growth <= 0) return AlertLevel.NONE;
        float seconds = 1 / t.growth;
        float brake = kmh / 3.6f * t.growth / 2 * (t.kind.vulnerable ? Thresholds.VULNERABLE_FACTOR : 1);
        if (seconds <= Thresholds.REACH_DANGER_S) return AlertLevel.DANGER;
        if (seconds > Thresholds.REACH_MAX_S || brake < Thresholds.BRAKE_WARNING) return AlertLevel.NONE;
        return brake >= Thresholds.BRAKE_DANGER ? AlertLevel.DANGER : AlertLevel.WARNING;
    }

    @Override
    public void reset(String sourceId) {
        memory.reset(sourceId);
    }
}
