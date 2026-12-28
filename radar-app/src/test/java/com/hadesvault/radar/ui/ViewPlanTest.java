/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.ui.ViewPlan.Mode;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ViewPlanTest {
    private static List<SourceConfig> of(Place... places) {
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
    public void offersOnlyWhatTheCamerasAllow() {
        assertFalse(ViewPlan.possible(Mode.TWO, of(Place.REAR)));
        assertTrue(ViewPlan.possible(Mode.TWO, of(Place.REAR, Place.LEFT)));
        assertFalse(ViewPlan.possible(Mode.FOUR, of(Place.REAR, Place.LEFT)));
        assertFalse(ViewPlan.possible(Mode.TOP, of(Place.REAR, Place.LEFT)));
        assertTrue(ViewPlan.possible(Mode.TOP, of(Place.TOP)));
    }

    @Test
    public void fallsBackToTheBiggestModeThatFits() {
        assertEquals(Mode.ONE, ViewPlan.usable(Mode.FOUR, of(Place.REAR)));
        assertEquals(Mode.TWO, ViewPlan.usable(Mode.FOUR, of(Place.REAR, Place.LEFT)));
        assertEquals(Mode.TWO, ViewPlan.usable(Mode.TOP, of(Place.REAR, Place.LEFT, Place.RIGHT)));
        assertEquals(Mode.TOP, ViewPlan.usable(Mode.TOP, CAR));
    }

    @Test
    public void goesThroughThePossibleModes() {
        assertEquals(Mode.TWO, ViewPlan.next(Mode.ONE, CAR));
        assertEquals(Mode.TOP, ViewPlan.next(Mode.FOUR, CAR));
        assertEquals(Mode.ONE, ViewPlan.next(Mode.TOP, CAR));
        assertEquals(Mode.ONE, ViewPlan.next(Mode.TWO, of(Place.REAR, Place.LEFT)));
        assertEquals(Mode.ONE, ViewPlan.next(Mode.ONE, of(Place.REAR)));
    }

    @Test
    public void dividesIntoPages() {
        assertEquals(2, ViewPlan.pages(Mode.FOUR, CAR));
        assertEquals("4130", ids(ViewPlan.shown(Mode.FOUR, CAR, 0)));
        assertEquals("2", ids(ViewPlan.shown(Mode.FOUR, CAR, 1)));
        assertEquals("2", ids(ViewPlan.shown(Mode.FOUR, CAR, 9)));
        assertEquals("41", ids(ViewPlan.shown(Mode.TWO, CAR, -1)));
        assertEquals(1, ViewPlan.pages(Mode.ONE, Collections.<SourceConfig>emptyList()));
        assertTrue(ViewPlan.shown(Mode.ONE, Collections.<SourceConfig>emptyList(), 0).isEmpty());
    }

    @Test
    public void topViewShowsNothingElse() {
        assertEquals(1, ViewPlan.pages(Mode.TOP, CAR));
        assertEquals("2", ids(ViewPlan.shown(Mode.TOP, CAR, 0)));
    }

    @Test
    public void findsThePageOfASource() {
        assertEquals(1, ViewPlan.pageOf(Mode.TWO, CAR, "cam:0"));
        assertEquals(3, ViewPlan.pageOf(Mode.ONE, CAR, "cam:0"));
        assertEquals(0, ViewPlan.pageOf(Mode.ONE, CAR, "cam:gone"));
    }

    @Test
    public void readsSavedNames() {
        assertEquals(Mode.TOP, Mode.of("TOP"));
        assertEquals(Mode.FOUR, Mode.of(null));
        assertEquals(Mode.FOUR, Mode.of("NINE"));
    }
}
