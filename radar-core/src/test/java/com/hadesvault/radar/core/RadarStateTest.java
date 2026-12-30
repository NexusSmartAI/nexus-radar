/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.car.Turn;
import com.hadesvault.radar.core.feature.Alert;
import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.core.source.SourceState;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class RadarStateTest {
    private static RadarState of(Outage.State outage, Banner... banners) {
        List<SourceView> views = new ArrayList<>();
        for (Banner b : banners) {
            views.add(new SourceView(new SourceConfig("rec:front"), SourceState.RUNNING,
                    StallWatch.State.RUNNING, b, new Scene()));
        }
        return new RadarState(true, false, views, null, Alert.NONE, Collections.emptyMap(), Motion.UNKNOWN, Turn.NONE, false,
                false, false, outage, null);
    }

    @Test
    public void itIsStartingUntilEachSideHasHadAnAnswer() {
        assertTrue(of(Outage.State.STARTING).starting());
        assertTrue(of(Outage.State.STARTING, Banner.OPENING, Banner.OPENING).starting());
        assertTrue(of(Outage.State.NONE, Banner.WATCHING, Banner.STARTING, Banner.WATCHING).starting());
        assertFalse(of(Outage.State.NONE, Banner.WATCHING, Banner.WARNING).starting());
        assertFalse("a fault is no start", of(Outage.State.NONE, Banner.WATCHING, Banner.STOPPED).starting());
        assertFalse("nothing is watched", of(Outage.State.NO_PICTURES, Banner.OPENING).starting());
        assertEquals(Outage.State.NO_PICTURES, of(Outage.State.NO_PICTURES).outage);
    }
}
