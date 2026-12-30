/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.Zone;
import com.hadesvault.radar.core.detect.Track;

/** How important one followed object is. Uses only what the picture shows; it knows no distance. */
public final class AlertRules {

    private AlertRules() {
    }

    public static AlertLevel level(Track t, Zone zone) {
        if (!t.confirmed || !t.kind.moves()) return AlertLevel.NONE;
        float size = Math.max(t.height(), 0.75f * t.width()) * t.kind.sizeFactor;
        int near = size >= Thresholds.BIG ? 2 : size >= Thresholds.MEDIUM ? 1 : 0;
        int growing = t.growth >= Thresholds.FAST_GROWTH ? 2 : t.growth >= Thresholds.SLOW_GROWTH ? 1 : 0;
        if (!zone.holds(t.left, t.right, t.bottom)) {
            // Beside the zone, but big and quickly getting bigger.
            return near > 0 && growing == 2 ? AlertLevel.NOTICE : AlertLevel.NONE;
        }
        int points = near + growing + (t.kind.vulnerable && near > 0 ? 1 : 0);
        return points >= 3 ? AlertLevel.DANGER : points >= 1 ? AlertLevel.WARNING : AlertLevel.NOTICE;
    }
}
