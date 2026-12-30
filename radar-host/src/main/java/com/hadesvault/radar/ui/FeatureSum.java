/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import com.hadesvault.radar.core.feature.FeatureId;
import com.hadesvault.radar.core.feature.FeatureStatus;
import com.hadesvault.radar.core.feature.Reason;
import com.hadesvault.radar.core.feature.Thresholds;

import java.util.Collection;

/** Puts the feature states into the groups that the user sees. Free of Android. */
final class FeatureSum {
    /**
     * WAITING: ready, but not at this speed or direction. PARTLY: a chosen view is not watched now. Neither may be counted
     * as working.
     */
    enum Group { WORKING, WAITING, NEEDS_SETUP, STOPPED, NOT_POSSIBLE, PARTLY }

    enum Range { ANY, STANDING, UP_TO, FROM }

    private FeatureSum() {
    }

    static Group group(FeatureStatus s) {
        switch (s.state) {
            case WORKING: return s.reason != Reason.NONE ? Group.WAITING
                    : s.missing.isEmpty() ? Group.WORKING : Group.PARTLY;
            case NEEDS_SETUP: return Group.NEEDS_SETUP;
            case NOT_POSSIBLE: return Group.NOT_POSSIBLE;
            default: return Group.STOPPED;
        }
    }

    /** One number for each group, in its order. */
    static int[] count(Collection<FeatureStatus> all) {
        int[] out = new int[Group.values().length];
        for (FeatureStatus s : all) out[group(s).ordinal()]++;
        return out;
    }

    static boolean any(Collection<FeatureStatus> all, Reason reason) {
        for (FeatureStatus s : all) {
            if (s.reason == reason) return true;
        }
        return false;
    }

    static Range range(FeatureId f) {
        if (!f.needsSpeed()) return Range.ANY;
        if (f.minKmh > 0) return Range.FROM;
        return f.maxKmh <= Thresholds.STANDING_MAX ? Range.STANDING : Range.UP_TO;
    }
}
