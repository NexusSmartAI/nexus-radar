/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.hadesvault.radar.core.car.Turn;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.Reversing;

import org.junit.Test;

public class RadarHostTest {
    /** It does not know whether the car drives backwards, but Radar can know the signal. */
    @Test
    public void theSeparateAppFollowsTheSignal() {
        RadarHost own = new RadarHost();
        assertNull(own.wantedView(Turn.NONE));
        assertNull("nobody knows the side", own.wantedView(Turn.ON));
        assertEquals(Place.LEFT, own.wantedView(Turn.LEFT));
        assertEquals(Place.RIGHT, own.wantedView(Turn.RIGHT));
    }

    @Test
    public void reversingComesBeforeTheSignal() {
        RadarHost knows = new RadarHost() {
            @Override
            public Reversing reversing() {
                return Reversing.YES;
            }
        };
        for (Turn t : Turn.values()) assertEquals(Place.REAR, knows.wantedView(t));
    }
}
