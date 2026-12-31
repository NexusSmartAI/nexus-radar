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

import com.hadesvault.radar.Watch;
import com.hadesvault.radar.core.Outage;
import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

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
        s.clear();
        assertTrue("still nothing", before.same(Cars.state(Cars.live(Place.REAR, s))));
        Cars.add(s, 1, Kind.CAR, 0.4f, 0.4f, 0.6f, 0.6f);
        s.clear();
        assertFalse("a box has gone", before.same(Cars.state(Cars.live(Place.REAR, s))));
    }

    private final Scene none = new Scene();

    @Test
    public void aSideIsWatchedOnlyWhileSomethingLooksAtItsPicture() {
        CarState s = state(live(Place.FRONT, none), dark(Place.LEFT), live(Place.RIGHT, null));
        assertEquals(Watch.YES, s.side(Place.FRONT).watch);
        assertEquals(Watch.NOT, s.side(Place.LEFT).watch);
        assertEquals("a picture alone is not enough", Watch.NOT, s.side(Place.RIGHT).watch);
        assertEquals("no camera", Watch.NOT, s.side(Place.REAR).watch);
        assertTrue(s.side(Place.LEFT).camera);
        assertFalse(s.side(Place.REAR).camera);
    }

    @Test
    public void aSideWithTwoCamerasTellsWhenOneIsMissing() {
        assertEquals(Watch.PARTLY, state(live(Place.REAR, none), dark(Place.REAR)).side(Place.REAR).watch);
        assertEquals(Watch.PARTLY, state(dark(Place.REAR), live(Place.REAR, none)).side(Place.REAR).watch);
    }

    @Test
    public void theViewFromAboveWatchesAllSides() {
        CarState s = state(live(Place.TOP, none), dark(Place.REAR));
        assertEquals(Watch.YES, s.around.watch);
        assertEquals(Watch.YES, s.side(Place.LEFT).watch);
        assertEquals("its own camera counts", Watch.NOT, s.side(Place.REAR).watch);
        s = state(dark(Place.TOP), live(Place.REAR, none));
        assertEquals(Watch.NOT, s.side(Place.LEFT).watch);
        assertEquals(Watch.YES, s.side(Place.REAR).watch);
    }

    @Test
    public void onlyWithoutAnyPictureIsRadarLost() {
        assertTrue(state(dark(Place.LEFT), dark(Place.REAR)).lost());
        assertFalse("a picture that nobody looks at is another fault", state(dark(Place.LEFT), live(Place.REAR, null)).lost());
        assertFalse("the first picture is on its way", state(new CarState.Camera("cam:1", Place.REAR, false, Watch.STARTING, null,
                AlertLevel.NONE, false)).lost());
        assertFalse("it does not run", CarState.still(CarState.Say.NOTHING).lost());
    }

    @Test
    public void theSignFollowsTheOutage() {
        List<CarState.Camera> all = Arrays.asList(dark(Place.LEFT), dark(Place.REAR));
        assertFalse("a short break", new CarState(all, CarState.Say.NOTHING, Outage.State.NONE).lost());
        assertTrue(new CarState(all, CarState.Say.NOTHING, Outage.State.NO_PICTURES).lost());
    }

    @Test
    public void withoutTheDetectorTheSignStandsThereUnlessSomethingMoved() {
        CarState.Camera blind = new CarState.Camera("cam:1", Place.REAR, true, Watch.NOT, null, AlertLevel.NONE, false);
        CarState.Say none = new CarState.Say(AlertLevel.NONE, "", "", "No side is watched now", "");
        CarState.Say moved = new CarState.Say(AlertLevel.NOTICE, "Something moved", "Something moved", "No side is watched now", "");
        CarState s = new CarState(Collections.singletonList(blind), none, Outage.State.NOT_WATCHED);
        assertTrue(s.lost() && s.silent());
        s = new CarState(Collections.singletonList(blind), moved, Outage.State.NOT_WATCHED);
        assertFalse("the alert goes before", s.silent());
        s = new CarState(Collections.singletonList(blind), none, Outage.State.NONE);
        assertFalse("for a moment only", s.silent());
    }

    @Test
    public void theInsideNeverAppears() {
        CarState s = state(live(Place.INSIDE, none));
        assertTrue(s.cameras.isEmpty());
        assertTrue(s.still);
    }

    @Test
    public void aLostCameraShowsNothingFound() {
        CarState.Camera c = new CarState.Camera("cam:1", Place.REAR, false, Watch.NOT, none, AlertLevel.WARNING, true);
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
        assertFalse("one of two views from above is lost", state(live(Place.TOP, none), live(Place.TOP, none))
                .looksLike(state(live(Place.TOP, none), dark(Place.TOP))));
    }

    /** In metres a thing moves also without a new answer of the detector. */
    @Test
    public void aThingThatMovedIsDrawnAgain() {
        Metres m = new Metres();
        CarState before = m.state();
        assertTrue(before.same(m.state()));
        assertTrue(before.looksLike(m.state()));
        m.look++;
        assertFalse(before.same(m.state()));
        assertTrue("but the ground is the same", before.looksLike(m.state()));
        assertFalse("without metres all stands elsewhere", before.same(Cars.state(before.cameras.toArray(new CarState.Camera[0]))));
    }

    @Test
    public void withoutAnyAnswerNothingIsPlaced() {
        Metres m = new Metres();
        assertTrue(m.state().placed());
        CarState dark = new CarState(java.util.Collections.singletonList(Cars.dark(Place.FRONT)), CarState.Say.NOTHING, null, m, 0);
        assertFalse(dark.placed());
    }
}
