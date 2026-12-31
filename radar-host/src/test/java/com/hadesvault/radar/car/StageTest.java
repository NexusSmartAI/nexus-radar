/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

public class StageTest {
    static final int[][] SIZES = {{200, 200}, {240, 160}, {320, 180}, {256, 487}, {520, 392}, {540, 487}, {800, 300}, {1280, 720},
            {720, 1280}, {64, 64}, {2048, 100}};

    @Test
    public void everythingIsInsideForAnySize() {
        for (int[] z : SIZES) {
            for (Stage.Scale scale : Stage.Scale.values()) {
                for (int words = 0; words < 2; words++) {
                    Stage s = new Stage(z[0], z[1], 18, words == 1, scale);
                    String size = z[0] + "x" + z[1] + " " + scale;
                    assertTrue(size + " the ring", s.ringX - s.ringRx > 0 && s.ringX + s.ringRx < z[0] && s.ringY - s.ringRy > 0
                            && s.ringY + s.ringRy < s.bottom + 0.1f);
                    assertTrue(size + " the car is in the ring", s.y - Stage.CAR_LONG * s.metre > s.ringY - s.ringRy
                            && s.y + Stage.CAR_LONG * s.metre < s.ringY + s.ringRy && Stage.CAR_WIDE * s.metre < s.ringRx);
                    assertEquals(size, words == 1, s.bottom < z[1] - 0.01f);
                    for (Place p : CarState.SIDES) {
                        float[] c = s.view(p, 1);
                        for (int i = 0; i < c.length; i += 2) {
                            assertTrue(size + p, c[i] >= 0 && c[i] <= z[0] && c[i + 1] >= 0 && c[i + 1] <= s.bottom + 0.1f);
                        }
                    }
                }
            }
        }
    }

    /** The numbers of the drawing that was chosen. */
    @Test
    public void theUsualCardIsAsItWasDrawn() {
        Stage s = new Stage(520, 392, 18, true, Stage.Scale.NEAR);
        assertEquals(260, s.ringX, 0.5);
        assertEquals(168, s.ringY, 1);
        assertEquals(246, s.ringRx, 1);
        assertEquals(157, s.ringRy, 1);
        assertEquals(24, s.metre, 0.2);
        assertEquals(181, s.y, 1);
        assertEquals(340, s.bottom, 0.5);
        Stage road = new Stage(520, 392, 18, true, Stage.Scale.ROAD);
        assertEquals(20, road.metre, 0.2);
        assertEquals(195, road.y, 1);
        Stage back = new Stage(520, 392, 18, true, Stage.Scale.BACK);
        assertEquals(27, back.metre, 0.2);
        assertEquals(71, back.y, 1);
        assertEquals("the ring never moves", s.ringY, back.ringY, 0);
        Stage full = new Stage(1280, 720, 18, true, Stage.Scale.NEAR);
        assertEquals(640, full.ringX, 0.5);
        assertEquals(336, full.ringY, 1);
        assertEquals(560, full.ringRx, 5);
        assertEquals(297, full.ringRy, 1);
        assertEquals(38, full.metre, 0.5);
        assertTrue(full.full && !s.full);
    }

    @Test
    public void theSidesLookTheRightWay() {
        Stage s = new Stage(540, 487, 18, true, Stage.Scale.NEAR);
        assertTrue(s.ringY(s.middle(Place.FRONT), 1) < s.lensY(Place.FRONT));
        assertTrue(s.ringY(s.middle(Place.REAR), 1) > s.lensY(Place.REAR));
        assertTrue(s.ringX(s.middle(Place.LEFT), 1) < s.lensX(Place.LEFT));
        assertTrue(s.ringX(s.middle(Place.RIGHT), 1) > s.lensX(Place.RIGHT));
        assertFalse(s.little);
        assertTrue(new Stage(240, 160, 18, true, Stage.Scale.NEAR).little);
    }

    /** Two arcs must never look like one. */
    @Test
    public void theArcsDoNotTouch() {
        for (Stage.Scale scale : Stage.Scale.values()) {
            Stage s = new Stage(520, 392, 18, true, scale);
            for (Place p : CarState.SIDES) {
                for (Place q : CarState.SIDES) {
                    if (p == q) continue;
                    double apart = Math.abs(Math.IEEEremainder(s.middle(p) - s.middle(q), 360));
                    assertTrue(scale + " " + p + " " + q, apart > s.half(p) + s.half(q) + 5);
                }
            }
        }
    }

    @Test
    public void theScaleChangesSeldom() {
        Stage.Choice c = new Stage.Choice();
        assertEquals(Stage.Scale.NEAR, c.of(false, Float.NaN, 0));
        assertEquals("nothing waits", Long.MAX_VALUE, c.dueMs);
        assertEquals("not yet", Stage.Scale.NEAR, c.of(false, 60, 3000));
        assertEquals("so a drawing is needed then", 5000, c.dueMs);
        assertEquals(Stage.Scale.ROAD, c.of(false, 60, 6000));
        assertEquals(Long.MAX_VALUE, c.dueMs);
        assertEquals("between both it stays", Stage.Scale.ROAD, c.of(false, 25, 20000));
        assertEquals(Stage.Scale.NEAR, c.of(false, 21, 21000));
        assertEquals("between both it stays", Stage.Scale.NEAR, c.of(false, 29, 40000));
        assertEquals(Stage.Scale.ROAD, c.of(false, 30, 41000));
        assertEquals("who reverses cannot wait", Stage.Scale.BACK, c.of(true, 0, 41100));
        assertEquals(Stage.Scale.BACK, c.of(false, 0, 42000));
        assertEquals(Stage.Scale.NEAR, c.of(false, 0, 46200));
    }
}
