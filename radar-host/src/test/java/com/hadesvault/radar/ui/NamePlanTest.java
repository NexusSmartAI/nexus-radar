/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Random;

public class NamePlanTest {
    private static final float W = 900, H = 500, LINE = 30;
    private final NamePlan plan = new NamePlan();

    private void place(float[] widths, float... boxes) {
        plan.place(widths.length, boxes, widths, LINE, W, H);
    }

    @Test
    public void standsAboveTheBox() {
        place(new float[]{60}, 100, 200, 300, 400);
        assertEquals(100, plan.left[0], 0);
        assertEquals(170, plan.top[0], 0);
    }

    @Test
    public void staysInThePicture() {
        place(new float[]{60}, 100, 10, 300, 400);
        assertEquals("inside of the box", 10, plan.top[0], 0);
        place(new float[]{60}, 880, 200, 900, 220);
        assertEquals(W - 60, plan.left[0], 0);
        place(new float[]{60}, 0, 0, W, H);
        assertTrue(plan.shown[0]);
        assertEquals(0, plan.top[0], 0);
        place(new float[]{W + 1}, 0, 0, W, H);
        assertFalse(plan.shown[0]);
    }

    @Test
    public void twoNamesDoNotLieOnEachOther() {
        place(new float[]{60, 60}, 100, 200, 300, 400, 110, 205, 310, 405);
        assertEquals("the first one has its usual place", 170, plan.top[0], 0);
        assertTrue(plan.shown[1]);
        assertEquals("the other goes to its right end", 250, plan.left[1], 0);
    }

    @Test
    public void theNameOfTheViewIsKeptFree() {
        plan.keepFree(120, 40, 0);
        place(new float[]{60}, 10, 35, 100, 300);
        assertTrue(plan.shown[0]);
        assertEquals("below the box", 300, plan.top[0], 0);
        place(new float[]{60}, 0, 0, 0, 0);
        assertFalse("an old box", plan.shown[0]);
    }

    @Test
    public void theBorderOfAnAlertCoversNoName() {
        plan.keepFree(0, 0, 14);
        place(new float[]{60, 60}, 860, 3, 900, 500, 0, 0, 30, 500);
        assertEquals(W - 14 - 60, plan.left[0], 0);
        assertEquals(14, plan.top[0], 0);
        assertEquals(14, plan.left[1], 0);
    }

    @Test
    public void manyBoxesNeverOverlapAndNeverLeave() {
        Random r = new Random(5);
        for (int n = 0; n < 500; n++) {
            float[] boxes = new float[32 * 4];
            float[] widths = new float[32];
            for (int i = 0; i < 32; i++) {
                boxes[i * 4] = r.nextFloat() * (W - 20);
                boxes[i * 4 + 1] = r.nextFloat() * (H - 20);
                boxes[i * 4 + 2] = boxes[i * 4] + 5 + r.nextFloat() * (W - 5 - boxes[i * 4]);
                boxes[i * 4 + 3] = boxes[i * 4 + 1] + 5 + r.nextFloat() * (H - 5 - boxes[i * 4 + 1]);
                widths[i] = 40 + r.nextInt(120);
            }
            place(widths, boxes);
            assertTrue("the most urgent one", plan.shown[0]);
            for (int i = 0; i < 32; i++) {
                if (!plan.shown[i]) continue;
                assertTrue(plan.left[i] >= 0 && plan.left[i] + widths[i] <= W + 0.01f);
                assertTrue(plan.top[i] >= 0 && plan.top[i] + LINE <= H + 0.01f);
                for (int k = 0; k < i; k++) {
                    assertFalse(plan.shown[k] && plan.left[i] < plan.left[k] + widths[k] && plan.left[k] < plan.left[i] + widths[i]
                            && Math.abs(plan.top[i] - plan.top[k]) < LINE);
                }
            }
        }
    }
}
