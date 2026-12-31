/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import android.os.SystemClock;

import com.hadesvault.radar.Watch;
import com.hadesvault.radar.core.Banner;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.SourceView;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.feature.FeatureId;
import com.hadesvault.radar.core.road.RoadMarks;
import com.hadesvault.radar.core.source.Place;

import java.util.ArrayList;
import java.util.List;

/** Makes the state of the car drawing from the state of Radar. */
public final class CarReading {
    private CarReading() {
    }

    public static CarState of(RadarState s, CarState.Say say) {
        List<CarState.Camera> cameras = new ArrayList<>();
        if (s.running && !s.settingUp) {
            for (SourceView v : s.sources) {
                if (v.config.place == Place.INSIDE) continue;
                boolean mine = v.config.id.equals(s.alert.sourceId);
                // The player is too slow now, but the words of the alert stand there, so its thing stands there as well.
                boolean urgent = mine && (v.banner == Banner.TOO_SLOW || v.banner == Banner.SELDOM) && s.alert.level != AlertLevel.NONE;
                cameras.add(new CarState.Camera(v.config.id, v.config.place, v.live(), Watch.of(v.live(), v.banner),
                        v.banner.live() || urgent ? v.scene : null, urgent, mine ? s.alert.level : AlertLevel.NONE,
                        mine && s.alert.feature == FeatureId.MOVED_NEAR, v.config.measured(), v.answeredMs));
            }
        }
        return new CarState(cameras, say, s.outage, cameras.isEmpty() ? null : s.around, SystemClock.elapsedRealtime(),
                new CarState.Drive(s.reversing, s.motion.kmh, lines(s)));
    }

    private static final long LINES_MS = 1000;

    /** Only while both are seen: a line that is only guessed is not drawn. */
    private static boolean lines(RadarState s) {
        for (SourceView v : s.sources) {
            if (v.road == null || !v.live()) continue;
            RoadMarks marks = new RoadMarks();
            v.road.copyTo(marks);
            // Radar does not look for them all the time, and an old line stands somewhere else by now.
            return marks.left.seen && marks.right.seen && SystemClock.elapsedRealtime() - marks.lookMs < LINES_MS;
        }
        return false;
    }
}
