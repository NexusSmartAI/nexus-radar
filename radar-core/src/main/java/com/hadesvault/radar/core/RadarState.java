/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import com.hadesvault.radar.core.around.Around;
import com.hadesvault.radar.core.detect.ModelFile;
import com.hadesvault.radar.core.feature.Alert;
import com.hadesvault.radar.core.feature.FeatureId;
import com.hadesvault.radar.core.feature.FeatureStatus;
import com.hadesvault.radar.core.feature.Motion;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Everything that a screen, widget or panel needs at one moment. Does not change. */
public final class RadarState {
    /** The user has started Radar. */
    public final boolean running;
    /** A single source is open for the set-up; there are no features and no alerts. */
    public final boolean settingUp;
    public final List<SourceView> sources;
    /** Whether this build can detect objects; null until it is known. */
    public final ModelFile.Status model;
    public final Alert alert;
    /** One entry for each feature. */
    public final Map<FeatureId, FeatureStatus> features;
    public final Motion motion;
    /**
     * Another app has taken a camera or uses one since the start, or the car drives backwards. Do not cover the screen: the
     * reversing view may be there.
     */
    public final boolean otherApp;
    /** The sound is on, but the player did not play the last tone. */
    public final boolean soundFailed;
    /** No camera is set up, so there is nothing to start. */
    public final boolean nothingSetUp;
    /** Whether no side of the car is watched now, and why. */
    public final Outage.State outage;
    /** All things around the car in metres; null when no camera gives them. It goes on with the time, and any thread may read it. */
    public final Around around;
    /** The car drives backwards, as the car itself or the driver says. */
    public final boolean reversing;

    RadarState(boolean running, boolean settingUp, List<SourceView> sources, ModelFile.Status model, Alert alert,
            Map<FeatureId, FeatureStatus> features, Motion motion, boolean otherApp, boolean soundFailed,
            boolean nothingSetUp, Outage.State outage, Around around) {
        this(running, settingUp, sources, model, alert, features, motion, otherApp, soundFailed, nothingSetUp, outage, around, false);
    }

    RadarState(boolean running, boolean settingUp, List<SourceView> sources, ModelFile.Status model, Alert alert,
            Map<FeatureId, FeatureStatus> features, Motion motion, boolean otherApp, boolean soundFailed,
            boolean nothingSetUp, Outage.State outage, Around around, boolean reversing) {
        this.reversing = reversing;
        this.running = running;
        this.settingUp = settingUp;
        this.sources = Collections.unmodifiableList(sources);
        this.model = model;
        this.alert = alert;
        this.features = Collections.unmodifiableMap(features);
        this.motion = motion;
        this.otherApp = otherApp;
        this.soundFailed = soundFailed;
        this.nothingSetUp = nothingSetUp;
        this.outage = outage;
        this.around = around;
    }

    /** Not every side has had its first answer since the start, so nobody may say that Radar is running. */
    public boolean starting() {
        if (!running || settingUp || outage.out()) return false;
        for (SourceView s : sources) {
            if (s.banner == Banner.OPENING || s.banner == Banner.STARTING) return true;
        }
        return sources.isEmpty();
    }

    /** @return null when it is not open */
    public SourceView source(String id) {
        for (SourceView s : sources) {
            if (s.config.id.equals(id)) return s;
        }
        return null;
    }
}
