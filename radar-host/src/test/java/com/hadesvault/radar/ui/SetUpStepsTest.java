/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.detect.LensShape;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.ui.SetUpSteps.Step;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class SetUpStepsTest {
    private static SourceConfig at(String id, Place place) {
        SourceConfig c = new SourceConfig(id);
        c.place = place;
        return c;
    }

    @Test
    public void stepsFitTheKindAndThePlace() {
        assertEquals(Arrays.asList(Step.PLACE, Step.TURN, Step.AREA, Step.LINES, Step.CHECK),
                SetUpSteps.of(at("cam:0", Place.FRONT)));
        assertEquals(Arrays.asList(Step.PART, Step.ANCHOR, Step.PLACE, Step.TURN, Step.AREA, Step.CHECK),
                SetUpSteps.of(at("screen:1", Place.TOP)));
        assertEquals(Arrays.asList(Step.PLACE, Step.TURN, Step.CHECK), SetUpSteps.of(at("cam:0", Place.INSIDE)));
    }

    @Test
    public void theRecorderHasNoPlaceToChoose() {
        assertEquals(Arrays.asList(Step.AREA, Step.LINES, Step.CHECK), SetUpSteps.of(SourceConfig.recorder(Place.LEFT)));
    }

    /** Another recorder: what the owner has said about the view can be changed there. */
    @Test
    public void aViewOfAnotherRecorderBeginsWithItsMirrorAndLens() {
        SourceConfig c = SourceConfig.recorder(Place.LEFT);
        c.laid = true;
        assertEquals(Arrays.asList(Step.VIEW, Step.AREA, Step.LINES, Step.CHECK), SetUpSteps.of(c));
        assertEquals(LensShape.WIDE, SetUpSteps.nextLens(LensShape.NORMAL));
        assertEquals("numbers of its own do not stop the round", LensShape.FISHEYE, SetUpSteps.nextLens(LensShape.WIDE.with(50, 3)));
        assertEquals(LensShape.NORMAL, SetUpSteps.nextLens(LensShape.FISHEYE));
    }

    @Test
    public void everyKindEndsWithTheCheck() {
        for (Place p : Place.values()) {
            for (String id : new String[]{"cam:0", "screen:1"}) {
                SourceConfig c = at(id, p);
                assertNull(SetUpSteps.move(c, Step.CHECK, 1));
                assertNull(SetUpSteps.move(c, SetUpSteps.of(c).get(0), -1));
            }
        }
        assertEquals(Step.AREA, SetUpSteps.move(at("cam:0", Place.TOP), Step.CHECK, -1));
    }

    @Test
    public void thePartIsChosenOnTheWholeUnturnedScreen() {
        SourceConfig c = at("screen:1", Place.REAR);
        c.turn = 90;
        c.mirror = true;
        c.partLeft = 200;
        c.partRight = 600;
        assertTrue(SetUpSteps.trial(c, Step.PART).same(SetUpSteps.trial(c, Step.ANCHOR)));
        SourceConfig t = SetUpSteps.trial(c, Step.PART);
        assertEquals(0, t.turn);
        assertFalse(t.mirror);
        assertEquals(0, t.partLeft);
        assertEquals(1000, t.partRight);
        assertEquals(200, c.partLeft);
        assertTrue(SetUpSteps.trial(c, Step.TURN).same(c));
    }

    @Test
    public void newScreenPartTakesTheFirstFreeNumber() {
        assertEquals("screen:1", SetUpSteps.newScreen(Collections.<SourceConfig>emptyList()));
        assertEquals("screen:2", SetUpSteps.newScreen(Arrays.asList(at("screen:3", Place.REAR),
                at("cam:2", Place.LEFT), at("screen:1", Place.FRONT))));
    }

    @Test
    public void edgesDoNotPushTheOppositeEdge() {
        SourceConfig c = at("screen:1", Place.REAR);
        c.partLeft = 100;
        c.partRight = 400;
        SetUpSteps.partLeft(c, 900);
        assertEquals(400 - SourceConfig.MIN_PART, c.partLeft);
        assertEquals(400, c.partRight);
        SetUpSteps.partRight(c, 0);
        assertEquals(400, c.partRight);
        SetUpSteps.partBottom(c, 5000);
        SetUpSteps.partTop(c, -5);
        assertEquals(1000, c.partBottom);
        assertEquals(0, c.partTop);
    }

    @Test
    public void linesKeepTheirOrderAndSurviveCleaning() {
        SourceConfig c = at("cam:0", Place.FRONT);
        SetUpSteps.mark(c, 50);
        assertEquals(SourceConfig.NO_LINE, c.markRow);
        SetUpSteps.lines(c, true);
        SetUpSteps.horizon(c, 99);
        assertEquals(c.markRow - SetUpSteps.LINE_GAP, c.horizon);
        SetUpSteps.mark(c, 0);
        c.clean();
        assertEquals(c.horizon + SetUpSteps.LINE_GAP, c.markRow);
        SetUpSteps.horizon(c, -20);
        assertEquals(0, c.horizon);
        SetUpSteps.lines(c, false);
        assertEquals(SourceConfig.NO_LINE, c.horizon);
        assertEquals(SourceConfig.NO_LINE, c.markRow);
    }
}
