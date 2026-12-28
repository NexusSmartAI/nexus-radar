/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.Zone;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.Track;
import com.hadesvault.radar.core.detect.Tracker;

/** Common questions about the boxes of followed objects. */
final class Boxes {
    private Boxes() {
    }

    /** Comparable size: the larger side, also for wide things, corrected for small and large kinds. */
    static float size(Track t) {
        return Math.max(t.height(), 0.75f * t.width()) * t.kind.sizeFactor;
    }

    /** Vehicles, bicycles and motorcycles. */
    static boolean rolls(Track t) {
        return t.kind.group == Kind.Group.VEHICLE || t.kind.group == Kind.Group.CYCLE;
    }

    /** Whether the middle of its lower edge stands in the zone. Stricter than Zone.holds, for things on the own way. */
    static boolean onTheWay(Track t, Zone zone) {
        float x = (t.left + t.right) / 2;
        return t.bottom >= zone.top && x >= zone.leftAt(t.bottom) && x <= zone.rightAt(t.bottom);
    }

    /** The nearest vehicle on the own way, or null. */
    static Track ahead(Tracker objects, Zone zone) {
        Track best = null;
        for (int i = 0; i < objects.count; i++) {
            Track t = objects.tracks[i];
            if (t.confirmed && rolls(t) && onTheWay(t, zone) && (best == null || t.bottom > best.bottom)) best = t;
        }
        return best;
    }
}
