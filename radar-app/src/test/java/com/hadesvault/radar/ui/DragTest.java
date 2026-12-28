/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.ui.Drag.Grip;
import com.hadesvault.radar.ui.SetUpSteps.Step;

import org.junit.Test;

public class DragTest {
    private static final int W = 400;
    private static final int H = 200;

    private static Drag at(Step step, SourceConfig c, float x, float y) {
        return Drag.start(step, c, x, y, W, H, 20);
    }

    /** Puts the finger on the handle and moves it. */
    private static void drag(Step step, SourceConfig c, Grip grip, float dx, float dy) {
        float x = Drag.handleX(grip, c) * W;
        float y = Drag.handleY(grip, c) * H;
        Drag d = at(step, c, x, y);
        assertEquals(grip, d.grip);
        d.move(c, x + dx, y + dy, W, H);
    }

    @Test
    public void areaHandlesFollowTheFinger() {
        SourceConfig c = new SourceConfig("cam:0");
        drag(Step.AREA, c, Grip.AREA_TOP, 0, 20);
        assertEquals(50, c.zoneTop);
        float before = Drag.handleX(Grip.AREA_RIGHT, c);
        drag(Step.AREA, c, Grip.AREA_RIGHT, 20, 0);
        assertEquals(before + 0.05f, Drag.handleX(Grip.AREA_RIGHT, c), 0.006f);
        assertEquals(50, c.zoneCenter);
        before = Drag.handleX(Grip.AREA_LEFT, c);
        drag(Step.AREA, c, Grip.AREA_LEFT, 20, 0);
        assertEquals(before + 0.05f, Drag.handleX(Grip.AREA_LEFT, c), 0.006f);
    }

    @Test
    public void theInsideMovesTheWholeArea() {
        SourceConfig c = new SourceConfig("cam:0");
        Drag d = at(Step.AREA, c, 200, 190);
        assertEquals(Grip.AREA_ALL, d.grip);
        d.move(c, 240, 180, W, H);
        assertEquals(60, c.zoneCenter);
        assertEquals(35, c.zoneTop);
        assertEquals(60, c.zoneWidth);
    }

    @Test
    public void nothingJumpsWhenTheFingerIsBesideTheHandle() {
        SourceConfig c = new SourceConfig("cam:0");
        SourceConfig old = c.copy();
        float x = Drag.handleX(Grip.AREA_RIGHT, c) * W + 12;
        float y = Drag.handleY(Grip.AREA_RIGHT, c) * H;
        at(Step.AREA, c, x, y).move(c, x, y, W, H);
        assertTrue(old.same(c));
    }

    @Test
    public void aWayThatIsTooLongEndsAtTheLimitAndComesBack() {
        SourceConfig c = new SourceConfig("cam:0");
        Drag d = at(Step.AREA, c, W / 2f, 80);
        d.move(c, W / 2f, 5000, W, H);
        assertEquals(80, c.zoneTop);
        d.move(c, W / 2f, 80, W, H);
        assertEquals(40, c.zoneTop);
    }

    @Test
    public void linesCanBeTakenAnywhereAndKeepTheirOrder() {
        SourceConfig c = new SourceConfig("cam:0");
        assertNull(at(Step.LINES, c, 10, 80));
        SetUpSteps.lines(c, true);
        Drag d = at(Step.LINES, c, 5, 85);
        assertEquals(Grip.HORIZON, d.grip);
        d.move(c, 5, 5000, W, H);
        assertEquals(75 - SetUpSteps.LINE_GAP, c.horizon);
        assertEquals(75, c.markRow);
        drag(Step.LINES, c, Grip.MARK, 0, 20);
        assertEquals(85, c.markRow);
    }

    @Test
    public void theScreenPartCanBeResizedAndMoved() {
        SourceConfig c = new SourceConfig("screen:1");
        drag(Step.PART, c, Grip.PART_START, 100, 100);
        drag(Step.PART, c, Grip.PART_END, -100, -20);
        assertEquals("250 500 750 900", part(c));
        Drag d = at(Step.PART, c, 200, 140);
        assertEquals(Grip.PART_ALL, d.grip);
        d.move(c, 5000, -5000, W, H);
        assertEquals("500 0 1000 400", part(c));
        assertNull(at(Step.PART, c, 20, 180));
    }

    @Test
    public void theFixedPlaceMovesAloneAndMustBeLearnedAgain() {
        SourceConfig c = new SourceConfig("screen:1");
        c.anchor = "old";
        Drag d = at(Step.ANCHOR, c, 200, 100);
        assertEquals(Grip.PART_ALL, d.grip);
        d.move(c, 100, 50, W, H);
        assertEquals("200 200 300 300", part(c.anchorArea()));
        assertEquals("the part stays", "0 0 1000 1000", part(c));
        assertEquals("", c.anchor);
        assertNull(at(Step.ANCHOR, c, 390, 190));
    }

    private static String part(SourceConfig c) {
        return c.partLeft + " " + c.partTop + " " + c.partRight + " " + c.partBottom;
    }

    @Test
    public void otherStepsHaveNothingToDrag() {
        SourceConfig c = new SourceConfig("cam:0");
        for (Step s : new Step[]{Step.PLACE, Step.TURN, Step.CHECK}) assertNull(at(s, c, 200, 150));
        assertNull(Drag.start(Step.AREA, c, 0, 0, 0, 0, 20));
        assertNotNull(at(Step.AREA, c, 200, 150));
    }

    @Test
    public void handlesStayOnThePicture() {
        SourceConfig c = new SourceConfig("cam:0");
        c.zoneWidth = 100;
        c.zoneCenter = 80;
        assertEquals(1, Drag.handleX(Grip.AREA_RIGHT, c), 0);
        c.zoneCenter = 20;
        assertEquals(0, Drag.handleX(Grip.AREA_LEFT, c), 0);
    }
}
