/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.StallWatch;
import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.Track;
import com.hadesvault.radar.core.detect.Tracker;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.core.source.SourceState;

/** Test help: calls one feature and keeps the strongest hint of the last call. */
final class Look implements Hints {
    final SourceConfig source = new SourceConfig("cam:0");
    final Tracker tracker = new Tracker();
    final Sight sight = new Sight();
    final Feature feature;
    /** The engine does this before the features. */
    private final FrozenWatch frozen = new FrozenWatch();
    AlertLevel level;
    Kind kind;
    int number;
    long now;

    Look(Feature feature, Place place, float kmh) {
        this.feature = feature;
        source.place = place;
        source.checked = true;
        sight.source = source;
        sight.state = SourceState.RUNNING;
        sight.flow = StallWatch.State.RUNNING;
        sight.motion = new Motion(kmh, Motion.Choice.NONE);
    }

    Look choose(Motion.Choice c) {
        sight.motion = sight.motion.withChoice(c);
        return this;
    }

    @Override
    public void add(AlertLevel to, Kind what, int id) {
        if (to.compareTo(level) <= 0) return;
        level = to;
        kind = what;
        number = id;
    }

    AlertLevel picture(byte[] grey, long ms) {
        now += ms;
        sight.now = now;
        sight.grey = grey;
        if (grey != null) {
            sight.flow = frozen.look(grey, now, sight.motion) ? StallWatch.State.FROZEN : StallWatch.State.RUNNING;
        }
        level = AlertLevel.NONE;
        kind = null;
        feature.look(sight, this);
        return level;
    }

    /** With the tracks as they are. */
    AlertLevel objects(long ms) {
        sight.objects = tracker;
        return picture(null, ms);
    }

    Track put(int id, Kind kind, float left, float top, float right, float bottom) {
        Track t = tracker.tracks[tracker.count++];
        t.begin(id, kind, box(left, top, right, bottom), now);
        t.kind = kind; // As after some looks.
        t.confirmed = true;
        return t;
    }

    /** The detector sees it at a new place. */
    void move(Track t, float left, float top, float right, float bottom, float growth, long ms) {
        t.left = left;
        t.top = top;
        t.right = right;
        t.bottom = bottom;
        t.growth = growth;
        t.lastMs = now + ms;
    }

    private static Detection box(float l, float t, float r, float b) {
        Detection d = new Detection();
        d.set(0, 0.9f, l, t, r, b);
        return d;
    }
}
