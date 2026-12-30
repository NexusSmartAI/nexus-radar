/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.Reversing;

import org.junit.Test;

public class RadarHostTest {
    /** Only reversing changes the large picture. The turn signal does not: nobody knows its side. */
    @Test
    public void theLivePageFollowsTheCar() {
        assertNull("the separate app does not know it", new RadarHost().wantedView());
        for (Reversing r : Reversing.values()) {
            RadarHost knows = new RadarHost() {
                @Override
                public Reversing reversing() {
                    return r;
                }
            };
            assertEquals(r == Reversing.YES ? Place.REAR : null, knows.wantedView());
        }
    }
}
