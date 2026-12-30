/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.StallWatch;
import com.hadesvault.radar.core.source.SourceState;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Picture frozen or camera lost. It has two halves with one memory: one looks at each picture, the other one is called
 * without pictures. Both always report the common result, so it does not matter which one was called last.
 * A loss is a warning only while the car drives; at low speed the factory reversing view may just use the camera. The
 * engine finds frozen pictures with {@link FrozenWatch}, also when this feature is switched off. Views of the recorder are always
 * lost together: then there is one sign and one sound for all of them, see Outage, and nothing comes from here.
 */
final class PictureLost implements Feature {
    /** Since when each source is bad. */
    private final Map<String, Long> bad;
    private final boolean onTick;

    private PictureLost(Map<String, Long> bad, boolean onTick) {
        this.bad = bad;
        this.onTick = onTick;
    }

    static List<Feature> both() {
        Map<String, Long> bad = new ConcurrentHashMap<>();
        List<Feature> two = new ArrayList<>();
        two.add(new PictureLost(bad, false));
        two.add(new PictureLost(bad, true));
        return two;
    }

    @Override
    public FeatureId id() {
        return FeatureId.PICTURE_LOST;
    }

    @Override
    public boolean onTick() {
        return onTick;
    }

    @Override
    public void look(Sight s, Hints out) {
        boolean stopped = s.state == SourceState.RUNNING
                && (s.flow == StallWatch.State.NO_FRAMES || s.flow == StallWatch.State.FROZEN);
        if (s.blind || !stopped && !lost(s.state)) {
            bad.remove(s.source.id);
            return;
        }
        long since = bad.computeIfAbsent(s.source.id, k -> s.now);
        boolean driving = s.motion.known() && s.motion.kmh > Thresholds.REVERSE_MAX;
        // A 360 window is often closed while driving, by the user or by itself, and another app may read the screen. That is
        // never loud.
        // The recorder writes to a stick, and a slow one holds it up for more than a second now and then. The picture is covered
        // meanwhile; the tone waits until the recorder counts as stopped, which its source tells by another state.
        boolean pause = s.source.isRecorder() && s.state == SourceState.RUNNING && s.flow == StallWatch.State.NO_FRAMES;
        boolean loud = driving && !pause && s.state != SourceState.NOT_SHOWN && s.state != SourceState.SCREEN_TAKEN
                && s.now - since <= Thresholds.LOST_LOUD_MS;
        out.add(loud ? AlertLevel.WARNING : AlertLevel.NOTICE, null, 1);
    }

    /** Not for sources that only wait for the user or for their turn. */
    private static boolean lost(SourceState s) {
        return s != null && (s.needsTap() || s == SourceState.MISSING || s == SourceState.PAUSED
                || s == SourceState.NO_STICK || s == SourceState.NOT_RECORDING
                || s == SourceState.BLOCKED || s == SourceState.NOT_SHOWN || s == SourceState.SCREEN_TAKEN);
    }

    @Override
    public void reset(String sourceId) {
        bad.remove(sourceId);
    }
}
