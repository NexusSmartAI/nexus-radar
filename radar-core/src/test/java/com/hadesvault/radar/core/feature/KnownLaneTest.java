/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.EngineRig;
import com.hadesvault.radar.core.road.DrawnRoad;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.core.source.SourceState;

import org.junit.Test;

/** Leaving the lane in the front view of the recorder, through the whole engine and without any set-up. */
public class KnownLaneTest {
    private long now = 100_000;
    private final EngineRig rig = new EngineRig(() -> now, work -> { }, (ms, work) -> { });
    private final DrawnRoad road = new DrawnRoad(22);

    /** @return the number of looks with this warning */
    private int drive(float kmh) {
        rig.motion(new Motion(kmh, Motion.Choice.NONE));
        rig.state(SourceState.RUNNING);
        int warned = 0;
        for (int i = 0; i < 50; i++) {
            float side = Math.max(0, i - 20) * 0.12f;
            now += 250;
            // The noise is another one each time, or the picture would count as frozen.
            rig.picture(Place.FRONT, road.clear().line(-4 - side).line(3 - side).noise(6, i).taken(now));
            rig.tick(false);
            if (rig.alert().feature == FeatureId.LANE_LEAVING) warned++;
        }
        assertTrue(rig.faults.toString(), rig.faults.isEmpty());
        return warned;
    }

    @Test
    public void needsNoSetUp() {
        SourceConfig c = SourceConfig.recorder(Place.FRONT);
        assertEquals(Reason.NONE, FeatureGate.setUp(FeatureId.LANE_LEAVING, new LaneLeaving(), c));
    }

    @Test
    public void warnsOnlyWhenFast() {
        assertEquals("too slow", 0, drive(45));
        now += 60_000;
        assertTrue(drive(80) > 0);
    }
}
