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
    static final int[][] SIZES = {{200, 200}, {240, 160}, {320, 180}, {256, 487}, {540, 487}, {800, 300}, {1280, 720},
            {720, 1280}, {64, 64}, {2048, 100}};

    @Test
    public void everythingIsInsideForAnySize() {
        for (int[] z : SIZES) {
            for (int words = 0; words < 2; words++) {
                Stage s = new Stage(z[0], z[1], 18, words == 1);
                String size = z[0] + "x" + z[1];
                assertTrue(size + " the car is inside", Stage.CAR_SIDE < s.right && Stage.CAR_END < s.bottom);
                assertEquals(size, z[0], (s.right - s.left) * s.unit, 0.1);
                assertEquals(size, z[1], (s.end - s.top) * s.unit, 0.1);
                assertEquals(size, words == 1, s.end > s.bottom + 0.01f);
                for (Place p : CarState.SIDES) {
                    float[] c = s.cone(p);
                    assertTrue(size + p, s.depth(p) > 20);
                    for (int i = 0; i < 6; i += 2) {
                        assertTrue(size + p, c[i] >= s.left - 0.1f && c[i] <= s.right + 0.1f);
                        assertTrue(size + p, c[i + 1] >= s.top - 0.1f && c[i + 1] <= s.bottom + 0.1f);
                    }
                }
            }
        }
    }

    @Test
    public void theSidesLookTheRightWay() {
        Stage s = new Stage(540, 487, 18, true);
        assertTrue(s.cone(Place.FRONT)[3] < s.cone(Place.FRONT)[1]);
        assertTrue(s.cone(Place.REAR)[3] > s.cone(Place.REAR)[1]);
        assertTrue(s.cone(Place.LEFT)[2] < s.cone(Place.LEFT)[0]);
        assertTrue(s.cone(Place.RIGHT)[2] > s.cone(Place.RIGHT)[0]);
        assertFalse(s.little);
        assertTrue(new Stage(240, 160, 18, true).little);
        assertEquals("half as far, half as wide", s.half(Place.REAR, s.depth(Place.REAR), 1) / 2,
                s.half(Place.REAR, s.depth(Place.REAR) / 2, 1), 0.01);
    }

    /** With places in metres the road needs more room, but nothing else may change. */
    @Test
    public void theRoadInMetresHasRoomOnEachSurface() {
        for (int[] z : new int[][]{{540, 423}, {540, 487}, {256, 487}, {256, 423}, {1096, 540}, {320, 180}, {240, 160}}) {
            String size = z[0] + "x" + z[1];
            Stage s = new Stage(z[0], z[1], 18, true, true);
            Stage before = new Stage(z[0], z[1], 18, true);
            assertEquals("figures and symbols on the same surfaces as before", before.little, s.little);
            assertTrue(size + " the own car stays easy to see", 2 * Stage.CAR_END * s.unit >= (s.little ? 48 : 90));
            assertTrue(size + " the next lane has room", s.right > 2.5f * Stage.HALF);
            assertTrue(size + " a car before the own one", (s.bottom - Stage.CAR_END) * s.unit > (s.little ? 35 : 100));
            assertTrue("20 m are on it", s.along.units(20) + Stage.CAR_END < s.bottom);
            for (Place p : CarState.SIDES) for (int i = 0; i < 6; i += 2) assertTrue(size + p, Math.abs(s.cone(p)[i]) <= s.right + 0.1f && Math.abs(s.cone(p)[i + 1]) <= s.bottom + 0.1f);
            assertTrue(before.along == null && before.aside == null);
        }
    }
}
