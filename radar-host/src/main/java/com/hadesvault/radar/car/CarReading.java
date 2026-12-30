/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import android.content.Context;

import com.hadesvault.radar.Names;
import com.hadesvault.radar.core.Banner;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.SourceView;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.feature.FeatureId;
import com.hadesvault.radar.core.source.Place;

import java.util.ArrayList;
import java.util.List;

/** Makes the state of the car drawing from the state of Radar. */
public final class CarReading {
    private CarReading() {
    }

    public static CarState of(Context c, RadarState s, CarState.Say say) {
        List<CarState.Camera> cameras = new ArrayList<>();
        if (s.running && !s.settingUp) {
            for (SourceView v : s.sources) {
                if (v.config.place == Place.INSIDE) continue;
                boolean mine = v.config.id.equals(s.alert.sourceId);
                cameras.add(new CarState.Camera(v.config.id, v.config.place, v.live(), problem(c, v),
                        v.banner.live() ? v.scene : null, mine ? s.alert.level : AlertLevel.NONE,
                        mine && s.alert.feature == FeatureId.MOVED_NEAR));
            }
        }
        return new CarState(cameras, say, s.turn);
    }

    /** The states of the detection say nothing about a missing picture. */
    private static String problem(Context c, SourceView v) {
        return v.live() || v.banner.compareTo(Banner.NOT_AVAILABLE) >= 0 ? "" : c.getString(Names.brief(v.banner));
    }
}
