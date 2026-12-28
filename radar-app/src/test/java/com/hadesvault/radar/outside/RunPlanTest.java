/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.outside.RunPlan.CarStart;

import org.junit.Test;

public class RunPlanTest {
    @Test
    public void typesFollowTheAndroidVersion() {
        assertEquals(0, RunPlan.types(26, true, true, true));
        assertEquals(0, RunPlan.types(28, true, true, true));
        assertEquals(RunPlan.LOCATION | RunPlan.PROJECTION, RunPlan.types(29, true, true, true));
        assertEquals(RunPlan.CAMERA | RunPlan.LOCATION, RunPlan.types(30, true, true, false));
        assertEquals(RunPlan.CAMERA, RunPlan.types(35, true, false, false));
    }

    @Test
    public void onlyGrantedTypesAreUsed() {
        assertEquals(0, RunPlan.types(34, false, false, false));
        assertEquals(RunPlan.PROJECTION, RunPlan.types(34, false, false, true));
    }

    @Test
    public void needsSomethingToWatch() {
        for (int sdk = 26; sdk <= 35; sdk++) {
            assertFalse(RunPlan.canStart(sdk, false, false, true, RunPlan.CAMERA));
            assertFalse(RunPlan.canStart(sdk, true, false, false, RunPlan.LOCATION));
            assertTrue(RunPlan.canStart(sdk, true, false, true, RunPlan.types(sdk, true, false, false)));
        }
    }

    @Test
    public void screenPartWorksWithoutCameraPermission() {
        assertTrue(RunPlan.canStart(28, false, true, false, 0));
        assertTrue(RunPlan.canStart(33, false, true, false, 0));
        // Android 14: only with the answer to the question, which gives the type.
        assertFalse(RunPlan.canStart(34, false, true, false, 0));
        assertTrue(RunPlan.canStart(34, false, true, false, RunPlan.PROJECTION));
    }

    @Test
    public void startWithCar() {
        for (int sdk = 26; sdk < 30; sdk++) {
            assertEquals(CarStart.DIRECT, RunPlan.withCar(sdk, true, true, true, true, true, false));
        }
        for (int sdk = 30; sdk <= 35; sdk++) {
            assertEquals(CarStart.ASK, RunPlan.withCar(sdk, true, true, true, true, true, true));
            assertEquals(CarStart.NOTHING, RunPlan.withCar(sdk, true, true, true, true, true, false));
        }
        assertEquals(CarStart.NOTHING, RunPlan.withCar(28, false, true, true, true, true, true));
        assertEquals(CarStart.NOTHING, RunPlan.withCar(28, true, true, false, true, true, true));
        assertEquals(CarStart.NOTHING, RunPlan.withCar(28, true, true, true, false, true, true));
        assertEquals(CarStart.NOTHING, RunPlan.withCar(28, true, true, true, true, false, true));
        assertEquals("the reversing camera was not tested", CarStart.NOTHING,
                RunPlan.withCar(28, true, false, true, true, true, true));
    }
}
