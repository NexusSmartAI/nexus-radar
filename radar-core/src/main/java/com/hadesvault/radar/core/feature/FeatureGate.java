/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;

/** Decides whether a feature may work now and what the user is told about it. */
public final class FeatureGate {
    /** The common facts for all features. */
    public static final class Facts {
        public boolean running;
        /** The detector can never work in this build. */
        public boolean noModel;
        /** It works, but its model has no class for things that stand low in the way. */
        public boolean noLowThings;
        public boolean modelLoading;
        public boolean modelFailed;
        /** It ended the app the last time and waits for a tap. */
        public boolean modelOff;
        /** It works, but looks at each source too rarely. */
        public boolean modelTooSlow;
        /** The user has switched on places in metres. Without this fact nothing that needs them is called working. */
        public boolean places;
        public Motion motion = Motion.UNKNOWN;
        public List<SourceConfig> sources = Collections.emptyList();
        /** IDs of the sources that give pictures now. */
        public List<String> live = Collections.emptyList();
    }

    private FeatureGate() {
    }

    /**
     * @param feature null when this version does not have it
     * @param on      the user's switch
     * @param broken  it was stopped after repeated faults
     */
    public static FeatureStatus status(FeatureId id, Feature feature, boolean on, boolean broken, Facts f) {
        if (feature == null) return no(Reason.NOT_BUILT);
        if (id.model && f.noModel) return no(Reason.NO_MODEL);
        if (id == FeatureId.LOW_OBSTACLE && f.noLowThings) return no(Reason.NOT_BUILT);
        if (!on) return stopped(Reason.SWITCHED_OFF);
        Reason setUp = Reason.NO_VIEW;
        boolean usable = false;
        boolean atSpeed = false;
        EnumSet<Place> watched = EnumSet.noneOf(Place.class);
        EnumSet<Place> missing = EnumSet.noneOf(Place.class);
        for (SourceConfig s : f.sources) {
            Reason r = setUp(id, feature, s);
            if (r == Reason.NONE && !f.places && feature.needsPlaces(s)) r = Reason.PLACES_OFF;
            if (r == Reason.NO_VIEW) continue;
            // Reporting a missing picture is just the work of this one.
            boolean now = r == Reason.NONE && (f.live.contains(s.id) || id == FeatureId.PICTURE_LOST);
            (now ? watched : missing).add(s.place);
            atSpeed |= now && (!f.motion.known() || feature.worksAt(s, f.motion.kmh));
            if (r == Reason.NONE) {
                usable = true;
            } else if (r.ordinal() > setUp.ordinal()) {
                setUp = r; // The step that is nearest to working.
            }
        }
        if (!usable) return new FeatureStatus(FeatureStatus.State.NEEDS_SETUP, setUp);
        if (!f.running) return stopped(Reason.NOT_RUNNING);
        if (broken || id.model && f.modelFailed) return stopped(Reason.FAILED);
        if (id.model && f.modelOff) return stopped(Reason.ENDED_THE_APP);
        if (id.model && f.modelLoading) return stopped(Reason.STARTING);
        if (watched.isEmpty()) return stopped(Reason.NO_PICTURE);
        Reason speed = speed(id, f.motion);
        if (speed == Reason.NO_SPEED) return stopped(speed);
        if (speed == Reason.NONE && !atSpeed) speed = Reason.WAITS_FOR_SPEED;
        Reason waits = speed != Reason.NONE ? speed : id.model && f.modelTooSlow ? Reason.TOO_SLOW : feature.waitsFor();
        return new FeatureStatus(FeatureStatus.State.WORKING, waits, watched, missing);
    }

    /** NONE, or what the user has to do before this view can be used. */
    public static Reason setUp(FeatureId id, Feature feature, SourceConfig s) {
        if (!id.uses(s.place)) return Reason.NO_VIEW;
        if (!s.checked) return Reason.VIEW_NOT_CHECKED;
        return feature.linesReady(s) ? Reason.NONE : Reason.LINES_MISSING;
    }

    /** NONE when the feature may look now. A known speed counts more than the driver's choice. */
    public static Reason speed(FeatureId id, Motion m) {
        if (!id.needsSpeed()) return Reason.NONE;
        if (m.known()) {
            if (m.kmh < id.minKmh || m.kmh > id.maxKmh) return Reason.WAITS_FOR_SPEED;
        } else if (m.choice == Motion.Choice.NONE) {
            return Reason.NO_SPEED;
        } else if (id.minKmh > 0 || id.maxKmh <= Thresholds.STANDING_MAX) {
            // Parking and reversing are slow, but not standing.
            return Reason.NO_SPEED;
        }
        return id == FeatureId.CROSS_TRAFFIC && m.choice != Motion.Choice.REVERSING
                ? Reason.WAITS_FOR_REVERSING : Reason.NONE;
    }

    private static FeatureStatus no(Reason r) {
        return new FeatureStatus(FeatureStatus.State.NOT_POSSIBLE, r);
    }

    private static FeatureStatus stopped(Reason r) {
        return new FeatureStatus(FeatureStatus.State.STOPPED, r);
    }
}
