/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.road;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.car.Attention;
import com.hadesvault.radar.core.car.Turn;
import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import org.junit.Test;

public class LanesTest {
    private static final Motion DRIVING = new Motion(70, Motion.Choice.NONE);
    private final DrawnRoad road = new DrawnRoad(GroundView.DOWN);
    private final GroundView view = new GroundView();
    private final LineFinder finder = new LineFinder();
    /** What one look costs. */
    private long work;
    private long worked;
    private final RoadWatch watch = RoadWatch.of(SourceConfig.recorder(Place.FRONT), () -> worked += work);
    private long now = 100_000;

    private int paint(DrawnRoad r) {
        fill(r);
        finder.look(view.ground);
        int n = 0;
        for (int i = 0; i < finder.count; i++) if (finder.paint(i)) n++;
        return n;
    }

    private void fill(DrawnRoad r) {
        byte[] rows = new byte[DrawnRoad.W * (GroundView.BOTTOM - GroundView.TOP)];
        r.greyRows(rows, GroundView.TOP, GroundView.BOTTOM);
        view.fill(rows);
    }

    private RoadMarks marks() {
        RoadMarks m = new RoadMarks();
        watch.copyTo(m);
        return m;
    }

    private boolean take(DrawnRoad r, Motion motion, boolean reversing, long at) {
        return watch.take(r, motion, reversing, true, true, at);
    }

    /** One look, 300 ms after the last one. */
    private RoadMarks look(DrawnRoad r, Attention signal) {
        now += RoadWatch.EACH_MS;
        assertTrue(take(r.taken(now), DRIVING, false, now));
        watch.look(signal);
        now += 100;
        return marks();
    }

    @Test
    public void findsFullAndBrokenAndOnlyOneLine() {
        assertEquals(2, paint(road.line(-4).line(3).noise(6, 1)));
        float right = Math.max(finder.side[0], finder.side[1]);
        assertEquals(3, right, 0.1f);
        assertEquals(1, paint(road.clear().line(-3.5f).noise(6, 2)));
        assertEquals(-3.5f, finder.side[0], 0.1f);
        assertEquals("broken", 1, paint(road.clear().line(3, 0.2f, 180, 4, 2).noise(6, 3)));
    }

    @Test
    public void otherThingsAreNoPaint() {
        assertEquals("road only", 0, paint(road.noise(8, 1)));
        assertEquals("a border of light ground", 0, paint(road.clear().beyond(3, 170).noise(6, 2)));
        assertEquals("a broad strip", 0, paint(road.clear().line(3, 1.2f, 180, 0, 0).noise(6, 3)));
        assertEquals("a dark seam", 0, paint(road.clear().line(-2, 0.2f, 40, 0, 0).noise(6, 4)));
        assertEquals("a pale edge before a bright wall", 0, paint(road.clear().beyond(3, 230).line(3, 0.2f, 255, 0, 0)));
    }

    @Test
    public void showsALineOnlyAfterSeveralLooksAndWhereItIs() {
        road.line(-4).line(3).noise(6, 1);
        assertFalse(look(road, Attention.NONE).any());
        assertFalse(look(road, Attention.NONE).any());
        RoadMarks m = look(road, Attention.NONE);
        assertTrue(m.left.seen && m.right.seen);
        for (int i = 0; i < RoadMarks.POINTS; i++) {
            int x = (int) (m.right.x(i) * DrawnRoad.W), y = (int) (m.right.y(i) * DrawnRoad.H);
            assertTrue(i + " is on the paint", (road.grey[y * DrawnRoad.W + x] & 0xFF) > 150);
        }
        assertTrue(m.left.fits(now));
        assertFalse(m.left.fits(now + 2 * RoadMarks.SHOW_MS));
        road.clear();
        look(road, Attention.NONE);
        assertFalse("gone soon", look(road, Attention.NONE).any());
    }

    @Test
    public void learnsHowFarTheCameraLooksDown() {
        DrawnRoad other = new DrawnRoad(GroundView.DOWN + 1.5f).line(-4).line(3);
        LaneWatch w = new LaneWatch();
        for (int i = 0; i < 200; i++) {
            view.down(w.down);
            fill(other);
            finder.look(view.ground);
            w.look(finder, i * 200L);
        }
        assertEquals(GroundView.DOWN + 1.5f, w.down, 0.4f);
    }

    /** The car goes to the side with 0.15 each look, so the lines go to the other one. @return times that it left the lane */
    private int drift(float step, Attention signal) {
        int before = marks().number;
        for (int i = 0; i < 12; i++) look(road.clear().line(-4).line(3), Attention.NONE);
        for (int i = 1; i <= 20; i++) look(road.clear().line(-4 - i * step).line(3 - i * step), signal);
        return marks().number - before;
    }

    @Test
    public void tellsOnceWhenTheCarLeavesTheLane() {
        assertEquals(1, drift(0.15f, Attention.NONE));
        assertEquals(Place.RIGHT, marks().crossed);
    }

    @Test
    public void silentWithTheSignalToThatSide() {
        assertEquals(0, drift(0.15f, Attention.of(Turn.RIGHT, false)));
        now += 60_000;
        assertEquals("the side is not known", 0, drift(0.15f, Attention.of(Turn.ON, false)));
        now += 60_000;
        assertEquals("the other side", 1, drift(0.15f, Attention.of(Turn.LEFT, false)));
    }

    @Test
    public void silentInTheLaneAndWhenAnotherLineAppearsNear() {
        for (int i = 0; i < 60; i++) {
            float sway = 0.6f * (float) Math.sin(i * 0.3);
            assertEquals(0, look(road.clear().line(-3.5f + sway).line(3.5f + sway), Attention.NONE).number);
        }
        for (int i = 0; i < 20; i++) assertEquals(0, look(road.clear().line(-3.5f).line(0.8f), Attention.NONE).number);
    }

    @Test
    public void looksOnlyWhileDrivingForward() {
        road.line(-4).line(3);
        for (int i = 0; i < 4; i++) look(road, Attention.NONE);
        assertTrue(marks().any());
        assertFalse(take(road, new Motion(10, Motion.Choice.NONE), false, now + 1000));
        assertFalse("nothing old stays", marks().any());
        assertFalse(take(road, Motion.UNKNOWN, false, now + 1000));
        assertFalse(take(road, DRIVING, true, now + 1000));
        assertNull(RoadWatch.of(SourceConfig.recorder(Place.REAR), () -> 0));
        assertNull(RoadWatch.of(new SourceConfig("cam:0"), () -> 0));
    }

    @Test
    public void restsLongerWhenALookCostsMore() {
        look(road.line(-4).line(3), Attention.NONE);
        work = 10;
        now += RoadWatch.EACH_MS;
        long start = now;
        assertTrue(take(road, DRIVING, false, now));
        assertEquals("reading and looking", 20, watch.look(Attention.NONE));
        assertFalse(take(road, DRIVING, false, start + 399));
        assertTrue("a twentieth of one core", take(road, DRIVING, false, start + 400));
    }

    @Test
    public void looksOnlyWhenSomebodyUsesTheLines() {
        Motion slow = new Motion(35, Motion.Choice.NONE), fast = new Motion(55, Motion.Choice.NONE);
        assertTrue("on the live page", RoadWatch.wanted(slow, false, true, false));
        assertFalse("the warning is far away", RoadWatch.wanted(slow, false, false, true));
        assertTrue("soon it can warn", RoadWatch.wanted(fast, false, false, true));
        assertFalse(RoadWatch.wanted(fast, false, false, false));
    }

    /** However far the camera looks down, all points are in the rows that are read. */
    @Test
    public void readsEnoughRows() {
        for (int off = -4; off <= 4; off++) {
            view.down(GroundView.DOWN + off);
            for (float ahead : new float[] {GroundView.NEAR, GroundView.NEAR + (GroundView.ROWS - 1) * GroundView.ROW}) {
                for (float side = -GroundView.SIDE; side <= GroundView.SIDE; side += 0.5f) {
                    view.project(side, ahead);
                    float y = view.y * GroundView.FROM_H - 0.5f;
                    assertTrue(off + " " + side + " " + ahead + " " + y, y >= GroundView.TOP && y < GroundView.BOTTOM - 1);
                }
            }
        }
    }

    @Test
    public void onePictureAtATimeAndNotTooOften() {
        assertTrue(take(road, DRIVING, false, now));
        assertFalse("still at work", take(road, DRIVING, false, now + 5000));
        watch.drop();
        assertFalse(take(road, DRIVING, false, now + 100));
        assertTrue(take(road, DRIVING, false, now + 5000));
    }
}
