/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.Zone;

import java.util.HashMap;
import java.util.Map;

/**
 * Something moved near the standing car. It cannot say what. Usually a silent notice; a short warning when it is large
 * and near, and only after a quiet time, because next to a street or in a queue something always moves.
 */
final class MovedNear implements Feature {
    private static final long NEVER = Long.MIN_VALUE;

    private static final class Quiet {
        long lastMs = NEVER;
        long loudMs = NEVER;
        boolean used;
    }

    private final Map<String, MovementFinder> finders = new HashMap<>();
    private final Map<String, Quiet> quiet = new HashMap<>();

    @Override
    public FeatureId id() {
        return FeatureId.MOVED_NEAR;
    }

    @Override
    public void look(Sight s, Hints out) {
        if (s.grey == null) return;
        MovementFinder f = finders.computeIfAbsent(s.source.id, k -> new MovementFinder());
        f.look(s.grey, s.now);
        if (!f.moving) return;
        Quiet q = quiet.computeIfAbsent(s.source.id, k -> new Quiet());
        if (q.lastMs == NEVER || s.now - q.lastMs > Thresholds.MOVE_QUIET_MS) q.used = false;
        q.lastMs = s.now;
        Zone zone = s.source.zone();
        boolean near = f.area >= Thresholds.MOVE_NEAR_AREA && f.bottom >= Thresholds.MOVE_NEAR_ROW
                && zone.holds(f.left, f.right, f.bottom);
        if (near && !q.used) {
            q.used = true;
            q.loudMs = s.now;
        }
        boolean loud = near && s.now - q.loudMs <= Thresholds.MOVE_LOUD_MS;
        out.add(loud ? AlertLevel.WARNING : AlertLevel.NOTICE, null, f.number);
    }

    /** The quiet time goes on, otherwise there would be a tone at each stop in a queue. */
    @Override
    public void reset(String sourceId) {
        finders.remove(sourceId);
    }
}
