/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PushPlanTest {
    private final PushPlan plan = new PushPlan();

    @Test
    public void picturesComeSeldomAndWordsSoon() {
        assertTrue(plan.due(1000, false, true, false) && plan.push(1000, false, false));
        assertFalse(plan.due(2900, false, true, false));
        assertTrue(plan.due(3000, false, true, false));
        assertFalse(plan.due(1400, true, false, false));
        assertTrue(plan.due(1500, true, false, false));
        assertFalse("without a picture only words count", plan.due(60_000, false, false, false));
    }

    @Test
    public void aPictureWaitsForItsFiguresButNotForLong() {
        plan.push(1000, false, false);
        assertFalse(plan.push(3000, false, true));
        assertTrue("again at the next turn", plan.due(3250, false, true, true));
        assertTrue(plan.push(3250, false, false));
        assertFalse(plan.push(5250, false, true));
        assertTrue(plan.push(5250 + PushPlan.WAIT_MS, false, true));
    }

    @Test
    public void newWordsNeverWaitAndTheFiguresFollow() {
        assertTrue(plan.push(1000, true, true));
        assertFalse("still being made", plan.due(1250, false, true, true));
        assertTrue(plan.due(1250, false, true, false));
        assertTrue(plan.push(1250, false, false));
        assertFalse(plan.due(1500, false, true, false));
    }
}
