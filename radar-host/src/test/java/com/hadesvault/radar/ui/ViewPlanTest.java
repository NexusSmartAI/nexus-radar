/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ViewPlanTest {
    static List<SourceConfig> of(Place... places) {
        List<SourceConfig> out = new ArrayList<>();
        for (int i = 0; i < places.length; i++) {
            SourceConfig c = new SourceConfig("cam:" + i);
            c.place = places[i];
            out.add(c);
        }
        return out;
    }

    private static String ids(List<SourceConfig> sources) {
        StringBuilder b = new StringBuilder();
        for (SourceConfig c : sources) b.append(c.cameraId());
        return b.toString();
    }

    private static final List<SourceConfig> CAR = of(Place.RIGHT, Place.REAR, Place.TOP, Place.LEFT, Place.FRONT);

    @Test
    public void sortsByPlaceAndKeepsTheOrderOfEqualPlaces() {
        assertEquals("41302", ids(ViewPlan.sorted(CAR)));
        assertEquals("120", ids(ViewPlan.sorted(of(Place.REAR, Place.FRONT, Place.FRONT))));
    }

    @Test
    public void dividesIntoPages() {
        assertEquals(2, ViewPlan.pages(CAR));
        assertEquals("4130", ids(ViewPlan.shown(CAR, 0)));
        assertEquals("2", ids(ViewPlan.shown(CAR, 1)));
        assertEquals("2", ids(ViewPlan.shown(CAR, 9)));
        assertEquals("4130", ids(ViewPlan.shown(CAR, -1)));
        assertEquals(1, ViewPlan.pages(Collections.<SourceConfig>emptyList()));
        assertTrue(ViewPlan.shown(Collections.<SourceConfig>emptyList(), 0).isEmpty());
    }

    @Test
    public void goesAroundWithASwipe() {
        assertEquals("cam:1", ViewPlan.next(CAR, "cam:4", 1));
        assertEquals("cam:2", ViewPlan.next(CAR, "cam:4", -1));
        assertEquals("cam:4", ViewPlan.next(CAR, "cam:2", 1));
        assertEquals("cam:4", ViewPlan.next(CAR, "cam:gone", 1));
        assertNull(ViewPlan.next(Collections.<SourceConfig>emptyList(), "", 1));
        assertEquals("to the left: the next one", 1, LivePane.swiped(-90, 10, 60));
        assertEquals(-1, LivePane.swiped(90, 10, 60));
        assertEquals("too short", 0, LivePane.swiped(-50, 0, 60));
        assertEquals("up or down", 0, LivePane.swiped(-90, 60, 60));
    }
}
