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
                    for (Place p : CarState.SIDES) {
                        float[] c = Halo.band(s.eye, Halo.longer(p), 0.02f, 0);
                        for (int i = 0; i < c.length; i += 2) {
                            assertTrue(size + " the halo, " + p, c[i] >= 0 && c[i] <= z[0] && c[i + 1] >= 0 && c[i + 1] <= s.bottom);
                        }
                    }
                    assertEquals(size, words == 1 && !s.column, s.bottom < z[1] - 0.01f);
                    assertTrue(size, s.most > Stage.CAR_LONG && s.leastY < -Stage.CAR_LONG);
                }
            }
        }
    }

    /** The numbers of the drawing that was chosen. */
    @Test
    public void theHomeScreenIsAsItWasDrawn() {
        Stage s = new Stage(720, 488, 18, true, Stage.Scale.DRIVE);
        assertTrue(s.column && !s.full && !s.little);
        assertEquals(1, s.size, 0);
        assertEquals(262, s.eye.x, 0.5);
        assertEquals(472, s.columnX, 0);
        assertEquals(232, s.columnWide, 0);
        assertEquals("14.3 metres ahead at the upper edge", 14.3, s.eye.ground(3), 0.05);
        assertEquals("10.5 behind at the lower one", -10.5, s.eye.ground(485), 0.05);
        Stage full = new Stage(1280, 720, 18, true, Stage.Scale.DRIVE);
        assertTrue(full.full && full.column);
        assertEquals("the same road", s.eye.ground(3), full.eye.ground(3 * full.size), 0.1);
    }

    @Test
    public void reversingHasMostRoomBehindTheCar() {
        for (int[] z : new int[][]{{720, 488}, {1280, 720}, {520, 392}, {360, 240}}) {
            Stage drive = new Stage(z[0], z[1], 18, true, Stage.Scale.DRIVE);
            Stage back = new Stage(z[0], z[1], 18, true, Stage.Scale.BACK);
            assertTrue(drive.eye.ground(0) > -drive.eye.ground(drive.bottom));
            assertTrue(-back.eye.ground(back.bottom) > 1.9f * back.eye.ground(0));
            assertTrue("and all is bigger there", back.eye.metre(-8) > drive.eye.metre(-8));
        }
    }

    /** Words stand beside the road, or below it when there is no room. */
    @Test
    public void theColumnNeverCoversTheRoad() {
        for (int[] z : SIZES) {
            for (Stage.Scale scale : Stage.Scale.values()) {
                Stage s = new Stage(z[0], z[1], 18, true, scale);
                if (!s.column) continue;
                assertTrue(z[0] + "", s.eye.x(Stage.CAR_WIDE + 2, -3, 0) < s.columnX);
                assertTrue(s.columnX + s.columnWide <= z[0]);
            }
        }
        assertTrue(new Stage(520, 392, 18, true, Stage.Scale.DRIVE).column);
        assertFalse("too small", new Stage(360, 240, 18, true, Stage.Scale.DRIVE).column);
        assertFalse("without words", new Stage(720, 488, 18, false, Stage.Scale.DRIVE).column);
    }

    @Test
    public void theScaleChangesSeldom() {
        Stage.Choice c = new Stage.Choice();
        assertEquals(Stage.Scale.DRIVE, c.of(false, Float.NaN, 0));
        assertEquals("nothing waits", Long.MAX_VALUE, c.dueMs);
        assertEquals("no speed changes the view", Stage.Scale.DRIVE, c.of(false, 90, 6000));
        assertEquals("who reverses cannot wait", Stage.Scale.BACK, c.of(true, 0, 41100));
        assertEquals("while parking the gear changes again and again", Stage.Scale.BACK, c.of(false, 0, 42000));
        assertEquals("so a drawing is needed then", 46100, c.dueMs);
        assertEquals(Stage.Scale.DRIVE, c.of(false, 0, 46200));
        assertEquals(Long.MAX_VALUE, c.dueMs);
        c.of(true, 0, 50000);
        assertEquals("nobody parks so fast", Stage.Scale.DRIVE, c.of(false, 13, 50100));
    }
}
