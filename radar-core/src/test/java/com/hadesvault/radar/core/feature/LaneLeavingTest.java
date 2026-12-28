/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

public class LaneLeavingTest {
    private static final int HORIZON = 81;
    private static final float WIDTH = 4;
    private final Look look = new Look(new LaneLeaving(), Place.FRONT, 90);
    private final LaneFinder finder = new LaneFinder();

    public LaneLeavingTest() {
        look.source.straight = true;
        look.source.horizon = 45;
    }

    private static Canvas road(long seed, float place, int pitch, int middle) {
        Canvas c = new Canvas(seed).flat(90).box(0, 0, Canvas.W, HORIZON + pitch, 170);
        c.line(HORIZON + pitch, middle, -place * WIDTH, 200, false);
        return c.line(HORIZON + pitch, middle, (1 - place) * WIDTH, 200, true).noise(4);
    }

    private int warnings(int pictures, java.util.function.IntFunction<Canvas> scene) {
        int n = 0;
        boolean before = false;
        for (int i = 0; i < pictures; i++) {
            boolean on = look.picture(scene.apply(i).bytes(), 100) != AlertLevel.NONE;
            if (on) assertEquals(AlertLevel.WARNING, look.level);
            if (on && !before) n++;
            before = on;
        }
        return n;
    }

    @Test
    public void findsThePlaceInTheLane() {
        int missed = 0;
        for (float place : new float[] {0.15f, 0.3f, 0.5f, 0.7f, 0.85f}) {
            for (int pitch = -4; pitch <= 4; pitch += 4) {
                for (int middle = 140; middle <= 180; middle += 20) {
                    finder.look(road(1, place, pitch, middle).bytes(), HORIZON);
                    String at = place + " " + pitch + " " + middle;
                    if (!finder.found) missed++;
                    else assertEquals(at, place, -finder.left / (finder.right - finder.left), 0.06f);
                }
            }
        }
        // Sometimes a broken line shows only gaps in one picture. That is no reason to lower the limits.
        assertTrue(missed + " of 45", missed <= 2);
    }

    @Test
    public void noLinesNoLane() {
        for (int i = 0; i < 40; i++) {
            finder.look(new Canvas(i).flat(90).box(0, 0, Canvas.W, HORIZON, 170).noise(5).bytes(), HORIZON);
            assertFalse(finder.found);
            finder.look(new Canvas(i).flat(30).noise(14).bytes(), HORIZON);
            assertFalse("night " + i, finder.found);
            finder.look(new Canvas(i).flat(70).rain(200).noise(6).bytes(), HORIZON);
            assertFalse("rain " + i, finder.found);
            finder.look(Canvas.yard(i, 0, 0).noise(4).bytes(), HORIZON);
            assertFalse("yard " + i, finder.found);
        }
    }

    @Test
    public void neverWarnsWithoutLines() {
        assertEquals(0, warnings(300, i -> new Canvas(i).flat(70).rain(250).noise(8)));
        assertEquals(0, warnings(300, i -> new Canvas(i).flat(25).noise(16)));
        assertEquals(0, warnings(100, i -> Canvas.yard(i, i * 5, 0).noise(4)));
    }

    @Test
    public void darkSeamsAreNoLines() {
        Canvas c = new Canvas(1).flat(120);
        c.line(HORIZON, 160, -2, 50, false).line(HORIZON, 160, 2, 50, false);
        finder.look(c.noise(3).bytes(), HORIZON);
        assertFalse(finder.found);
    }

    @Test
    public void warnsOnceWhenDriftingOut() {
        assertEquals(0, warnings(40, i -> road(i, 0.5f, 0, 160)));
        assertEquals(1, warnings(60, i -> road(100 + i, Math.max(0.12f, 0.5f - i * 0.012f), 0, 160)));
        assertEquals("only again after the middle", 0, warnings(40, i -> road(200 + i, 0.12f, 0, 160)));
    }

    @Test
    public void warnsToTheRightToo() {
        warnings(40, i -> road(i, 0.5f, 0, 160));
        assertEquals(1, warnings(60, i -> road(100 + i, Math.min(0.88f, 0.5f + i * 0.012f), 0, 160)));
    }

    @Test
    public void swayingPitchAndTurningInTheLaneAreSilent() {
        assertEquals(0, warnings(300, i -> road(i, 0.5f + 0.15f * (float) Math.sin(i * 0.07),
                Math.round(3 * (float) Math.sin(i * 0.9)), 160 + Math.round(20 * (float) Math.sin(i * 0.05)))));
    }

    @Test
    public void silentWhenItStartsAtTheEdgeOrLosesTheLines() {
        assertEquals("never was in the middle", 0, warnings(60, i -> road(i, 0.12f, 0, 160)));
        warnings(40, i -> road(100 + i, 0.5f, 0, 160));
        warnings(20, i -> new Canvas(i).flat(90).noise(4));
        assertEquals(0, warnings(40, i -> road(200 + i, 0.12f, 0, 160)));
    }

    @Test
    public void saysThatItWaitsWithoutLines() {
        assertEquals(Reason.WAITS_FOR_LINES, look.feature.waitsFor());
        warnings(20, i -> road(i, 0.5f, 0, 160));
        assertEquals(Reason.NONE, look.feature.waitsFor());
        warnings(40, i -> new Canvas(i).flat(90).noise(4));
        assertEquals(Reason.WAITS_FOR_LINES, look.feature.waitsFor());
        warnings(20, i -> road(i, 0.5f, 0, 160));
        look.feature.reset(look.source.id);
        assertEquals(Reason.WAITS_FOR_LINES, look.feature.waitsFor());
    }

    @Test
    public void needsAStraightPictureWithAHorizon() {
        assertTrue(look.feature.linesReady(look.source));
        look.source.straight = false;
        assertFalse(look.feature.linesReady(look.source));
        look.source.straight = true;
        look.source.horizon = -1;
        assertFalse(look.feature.linesReady(look.source));
    }
}
