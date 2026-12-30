/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import com.hadesvault.radar.Watched;
import com.hadesvault.radar.core.Banner;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.SourceView;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.feature.FeatureId;

import java.util.ArrayList;
import java.util.List;

/**
 * Decides when Radar rings because it has not one live picture. That is worse than any single fault: the sign on the screen
 * says it, but the driver looks at the road. Once for each time without pictures, and not for a short break. No Android classes.
 */
final class Outage {
    /** The recorder and the cameras can need a moment, for example when the recorder begins a new file. */
    static final long BREAK_MS = 3000;
    /** Pictures that come and go at once again are still the same fault. */
    static final long OVER_MS = 10_000;

    private static final long NOT = -1;
    private long noneMs = NOT;
    private long goodMs = NOT;
    private boolean told;

    boolean rings(RadarState s, long now) {
        boolean lost = s.alert.feature == FeatureId.PICTURE_LOST && s.alert.level.compareTo(AlertLevel.WARNING) >= 0;
        List<Banner> why = new ArrayList<>();
        for (SourceView v : s.sources) why.add(v.banner);
        return rings(Watched.of(s).title() == Watched.Title.NO_PICTURES, lost || taken(why), now);
    }

    /** Another app shows the cameras, most likely the reversing view. The recorder of the player goes on then. */
    static boolean taken(List<Banner> all) {
        for (Banner b : all) {
            if (b != Banner.CAMERA_IN_USE && b != Banner.CAMERA_LOST && b != Banner.CAMERA_PAUSED) return false;
        }
        return !all.isEmpty();
    }

    /**
     * Called again and again while Radar runs.
     *
     * @param none Radar has no live picture, and none is on its way
     * @param told the driver knows it already: an alert has just rung for it, or another app shows the cameras now
     * @param now  a clock in milliseconds that only goes on
     * @return true when it should ring now
     */
    boolean rings(boolean none, boolean told, long now) {
        if (!none) {
            noneMs = NOT;
            if (goodMs == NOT) goodMs = now;
            if (now - goodMs >= OVER_MS) this.told = false;
            return false;
        }
        goodMs = NOT;
        if (noneMs == NOT) noneMs = now;
        this.told |= told;
        if (this.told || now - noneMs < BREAK_MS) return false;
        this.told = true;
        return true;
    }
}
