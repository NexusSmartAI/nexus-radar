/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import org.junit.Test;

import java.util.Collections;
import java.util.List;

public class ViewChooserTest {
    private static final String FRONT = "cam:0", REAR = "cam:1", LEFT = "cam:2", RIGHT = "cam:3";
    private static final List<SourceConfig> CAR = ViewPlanTest.of(Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT);

    @Test
    public void followsTheCar() {
        ViewChooser c = new ViewChooser(true);
        assertEquals(FRONT, c.shown(0, null, CAR));
        assertEquals(REAR, c.shown(100, Place.REAR, CAR));
        assertEquals(LEFT, c.shown(200, Place.LEFT, CAR));
        assertEquals("the lamp is dark between two flashes", LEFT, c.shown(700, null, CAR));
        assertEquals(LEFT, c.shown(1000, Place.LEFT, CAR));
        assertEquals(FRONT, c.shown(1001 + ViewChooser.HOLD_MS, null, CAR));
    }

    @Test
    public void aTapWinsForAWhile() {
        ViewChooser c = new ViewChooser(true);
        c.tap(RIGHT, 1000);
        assertEquals(RIGHT, c.shown(1000, Place.REAR, CAR));
        assertEquals(RIGHT, c.shown(999 + ViewChooser.TAP_MS, Place.REAR, CAR));
        assertEquals(REAR, c.shown(1000 + ViewChooser.TAP_MS, Place.REAR, CAR));
    }

    @Test
    public void switchedOffItStays() {
        ViewChooser c = new ViewChooser(true);
        assertEquals(LEFT, c.shown(0, Place.LEFT, CAR));
        c.byItself(false);
        assertEquals(LEFT, c.shown(100_000, Place.REAR, CAR));
        c.tap(RIGHT, 100_000);
        assertEquals(RIGHT, c.shown(900_000, null, CAR));
        c.byItself(true);
        assertEquals(REAR, c.shown(900_001, Place.REAR, CAR));
    }

    @Test
    public void takesWhatIsThere() {
        ViewChooser c = new ViewChooser(true);
        List<SourceConfig> two = ViewPlanTest.of(Place.FRONT, Place.REAR);
        assertEquals("no camera on this side", FRONT, c.shown(0, Place.LEFT, two));
        assertEquals("cam:0", new ViewChooser(true).shown(0, null, ViewPlanTest.of(Place.LEFT)));
        c.tap("cam:9", 0);
        assertEquals("the tapped one is gone", FRONT, c.shown(1, null, two));
        assertNull(c.shown(2, null, Collections.emptyList()));
    }
}
