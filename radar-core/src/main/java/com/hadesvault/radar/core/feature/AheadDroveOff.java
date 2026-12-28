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
 * The vehicle that stood ahead gets clearly smaller. Only a silent notice, because a tone could be taken for "go".
 * Nothing is said when the vehicle just disappears from the detection, or when anything else is on the way.
 */
final class AheadDroveOff implements Feature {
    private static final class Ahead {
        int id = -1;
        float size;
        long sinceMs;
        boolean left;
        long leftMs;

        void begin(Track t, float standing, long now) {
            id = t.id;
            size = standing;
            sinceMs = now;
            left = false;
        }
    }

    private final Map<String, Ahead> sources = new HashMap<>();

    @Override
    public FeatureId id() {
        return FeatureId.AHEAD_DROVE_OFF;
    }

    @Override
    public void look(Sight s, Hints out) {
        if (s.objects == null) return;
        Ahead a = sources.computeIfAbsent(s.source.id, k -> new Ahead());
        Zone zone = s.source.zone();
        Track t = Boxes.ahead(s.objects, zone);
        if (t == null) {
            a.id = -1;
            return;
        }
        float size = Boxes.size(t);
        if (t.id != a.id) {
            a.begin(t, size, s.now);
            return;
        }
        if (!a.left) {
            if (s.now - a.sinceMs < Thresholds.AHEAD_STOOD_MS) {
                if (size < Thresholds.AHEAD_MIN_SIZE || Math.abs(size / a.size - 1) > Thresholds.AHEAD_STEADY) {
                    a.begin(t, size, s.now);
                }
                return;
            }
            if (size > Thresholds.AHEAD_GONE_SIZE * a.size || t.growth >= 0) return;
            a.left = true;
            a.leftMs = s.now;
        }
        if (s.now - a.leftMs > Thresholds.AHEAD_SHOW_MS || somethingElse(s, zone, t)) return;
        out.add(AlertLevel.NOTICE, null, t.id);
    }

    /** Also things that are not confirmed yet. */
    private static boolean somethingElse(Sight s, Zone zone, Track ahead) {
        for (int i = 0; i < s.objects.count; i++) {
            Track t = s.objects.tracks[i];
            if (t != ahead && zone.holds(t.left, t.right, t.bottom)) return true;
        }
        return false;
    }

    @Override
    public void reset(String sourceId) {
        sources.remove(sourceId);
    }
}
