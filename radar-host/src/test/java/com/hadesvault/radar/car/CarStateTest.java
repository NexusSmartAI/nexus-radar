/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static com.hadesvault.radar.car.Cars.dark;
import static com.hadesvault.radar.car.Cars.live;
import static com.hadesvault.radar.car.Cars.state;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.car.CarState.Light;
import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.car.Turn;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

public class CarStateTest {
    /** The surface is drawn again only when something differs. */
    @Test
    public void anEqualMomentNeedsNoNewDrawing() {
        Scene s = new Scene();
        CarState before = Cars.state(Cars.live(Place.REAR, s));
        assertTrue(before.same(Cars.state(Cars.live(Place.REAR, s))));
        assertFalse(before.same(null));
        assertFalse(before.same(Cars.state(Cars.dark(Place.REAR))));
        assertFalse(before.same(Cars.state(Cars.live(Place.REAR, new Scene()))));
        assertFalse(before.same(Cars.state(Cars.live(Place.REAR, s, AlertLevel.WARNING, false))));
        assertFalse(before.same(new CarState(before.cameras, Cars.message("Stopped", ""))));
        assertFalse("blinks", new CarState(before.cameras, CarState.Say.NOTHING, Turn.LEFT)
                .same(new CarState(before.cameras, CarState.Say.NOTHING, Turn.LEFT)));
        s.clear();
        assertTrue("still nothing", before.same(Cars.state(Cars.live(Place.REAR, s))));
        Cars.add(s, 1, Kind.CAR, 0.4f, 0.4f, 0.6f, 0.6f);
        s.clear();
        assertFalse("a box has gone", before.same(Cars.state(Cars.live(Place.REAR, s))));
    }

    private final Scene none = new Scene();

    @Test
    public void onlyALivePictureIsLit() {
        CarState s = state(live(Place.FRONT, none), dark(Place.LEFT), live(Place.RIGHT, null));
        assertEquals(Light.LIT, s.side(Place.FRONT).light);
        assertEquals(Light.DARK, s.side(Place.LEFT).light);
        assertEquals("Taken away", s.side(Place.LEFT).problem);
        assertEquals("nothing is recognised", Light.WEAK, s.side(Place.RIGHT).light);
        assertEquals("no camera", Light.NONE, s.side(Place.REAR).light);
        assertTrue(s.missing(Place.LEFT));
        assertFalse(s.missing(Place.REAR));
    }

    @Test
    public void aSideWithTwoCamerasTellsWhenOneIsMissing() {
        CarState s = state(live(Place.REAR, none), dark(Place.REAR));
        assertEquals(Light.WEAK, s.side(Place.REAR).light);
        assertTrue(s.missing(Place.REAR));
    }

    @Test
    public void theViewFromAboveWatchesAllSides() {
        CarState s = state(live(Place.TOP, none), dark(Place.REAR));
        assertEquals(Light.LIT, s.around.light);
        assertEquals(Light.AROUND, s.side(Place.LEFT).light);
        assertEquals("its own camera counts", Light.DARK, s.side(Place.REAR).light);
        s = state(dark(Place.TOP), live(Place.REAR, none));
        assertEquals(Light.DARK, s.side(Place.LEFT).light);
        assertTrue(s.missing(Place.LEFT));
        assertFalse(s.missing(Place.REAR));
    }

    @Test
    public void theInsideNeverAppears() {
        CarState s = state(live(Place.INSIDE, none));
        assertTrue(s.cameras.isEmpty());
        assertTrue(s.still);
    }

    @Test
    public void aLostCameraShowsNothingFound() {
        CarState.Camera c = new CarState.Camera("cam:1", Place.REAR, false, "Stopped", none, AlertLevel.WARNING, true);
        assertEquals(null, c.scene);
        assertFalse(c.moved);
        assertEquals("the loss is an alert of its own", AlertLevel.WARNING, state(c).side(Place.REAR).level);
    }

    @Test
    public void theGroundIsDrawnAgainOnlyWhenItLooksDifferent() {
        CarState s = state(live(Place.REAR, none));
        assertFalse(s.looksLike(null));
        assertTrue(s.looksLike(state(live(Place.REAR, new Scene()))));
        assertFalse(s.looksLike(state(dark(Place.REAR))));
        assertFalse(s.looksLike(state(live(Place.REAR, none, AlertLevel.DANGER, false))));
        assertFalse(s.looksLike(state(live(Place.REAR, none, AlertLevel.NONE, true))));
        assertFalse(s.looksLike(state(live(Place.REAR, none), live(Place.LEFT, none))));
        assertFalse(s.looksLike(CarState.still(CarState.Say.NOTHING)));
        assertFalse("one of two views from above is lost", state(live(Place.TOP, null), live(Place.TOP, none))
                .looksLike(state(live(Place.TOP, none), dark(Place.TOP))));
    }
}
