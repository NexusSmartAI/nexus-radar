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
            assertFalse(RunPlan.canStart(sdk, false, false, false, true, RunPlan.CAMERA));
            assertFalse(RunPlan.canStart(sdk, true, false, false, false, RunPlan.LOCATION));
            assertTrue(RunPlan.canStart(sdk, true, false, false, true, RunPlan.types(sdk, true, false, false)));
        }
    }

    @Test
    public void screenPartWorksWithoutCameraPermission() {
        assertTrue(RunPlan.canStart(28, false, true, false, false, 0));
        assertTrue(RunPlan.canStart(33, false, true, false, false, 0));
        // Android 14: only with the answer to the question, which gives the type.
        assertFalse(RunPlan.canStart(34, false, true, false, false, 0));
        assertTrue(RunPlan.canStart(34, false, true, false, false, RunPlan.PROJECTION));
    }

    @Test
    public void theRecorderNeedsNoCameraAndNoTest() {
        for (int sdk = 26; sdk < 34; sdk++) assertTrue(RunPlan.canStart(sdk, false, false, true, false, 0));
        assertFalse("Android 14 wants a type", RunPlan.canStart(34, false, false, true, false, 0));
        assertEquals(CarStart.DIRECT, RunPlan.withCar(28, true, false, true, false, true, false, false));
        assertEquals(CarStart.NOTHING, RunPlan.withCar(28, true, false, false, false, true, false, false));
        assertEquals(CarStart.NOTHING, RunPlan.withCar(28, false, false, true, false, true, false, false));
        assertEquals("a camera would be opened too", CarStart.NOTHING,
                RunPlan.withCar(28, true, false, true, true, true, true, false));
    }

    /** While no camera may be opened, a chosen camera counts as none, see RadarNeeds.cameras. */
    @Test
    public void aClosedCameraStartsNothing() {
        for (int sdk = 26; sdk <= 36; sdk++) {
            assertEquals(CarStart.NOTHING, RunPlan.withCar(sdk, true, true, true, false, false, true, true));
            assertFalse(RunPlan.canStart(sdk, false, false, false, true, RunPlan.LOCATION));
        }
    }

    @Test
    public void theRecorderWithoutTheSpeedHasATypeOnNewAndroid() {
        for (int sdk = 26; sdk < 34; sdk++) assertEquals(0, RunPlan.orFiles(sdk, 0, true));
        for (int sdk = 34; sdk <= 36; sdk++) {
            int types = RunPlan.orFiles(sdk, RunPlan.types(sdk, false, false, false), true);
            assertEquals(RunPlan.SPECIAL, types);
            assertTrue(RunPlan.canStart(sdk, false, false, true, false, types));
            assertEquals("only when there is no better one", RunPlan.LOCATION, RunPlan.orFiles(sdk, RunPlan.LOCATION, true));
            assertEquals("nothing to watch", 0, RunPlan.orFiles(sdk, 0, false));
        }
    }

    @Test
    public void startWithCar() {
        for (int sdk = 26; sdk < 30; sdk++) {
            assertEquals(CarStart.DIRECT, RunPlan.withCar(sdk, true, true, true, true, false, true, false));
        }
        for (int sdk = 30; sdk <= 35; sdk++) {
            assertEquals(CarStart.ASK, RunPlan.withCar(sdk, true, true, true, true, false, true, true));
            assertEquals(CarStart.NOTHING, RunPlan.withCar(sdk, true, true, true, true, false, true, false));
        }
        assertEquals(CarStart.NOTHING, RunPlan.withCar(28, false, true, true, true, false, true, true));
        assertEquals(CarStart.NOTHING, RunPlan.withCar(28, true, true, false, true, false, true, true));
        assertEquals(CarStart.NOTHING, RunPlan.withCar(28, true, true, true, false, false, true, true));
        assertEquals(CarStart.NOTHING, RunPlan.withCar(28, true, true, true, true, false, false, true));
        assertEquals("the reversing camera was not tested", CarStart.NOTHING,
                RunPlan.withCar(28, true, false, true, true, false, true, true));
    }

    @Test
    public void itComesBackByItselfOnlyWhereAndroidAllowsIt() {
        for (int sdk = 26; sdk < 30; sdk++) assertEquals(CarStart.DIRECT, RunPlan.comeBack(sdk, false, false));
        for (int sdk = 30; sdk <= 35; sdk++) {
            assertEquals(CarStart.ASK, RunPlan.comeBack(sdk, true, false));
            assertEquals("the driver sees a screen of the app", CarStart.DIRECT, RunPlan.comeBack(sdk, false, true));
            assertEquals(CarStart.NOTHING, RunPlan.comeBack(sdk, false, false));
        }
    }

    @Test
    public void afterTheSetUpRadarStartsOnlyWhenNothingIsMissing() {
        for (int i = 0; i < 16; i++) {
            assertEquals(i == 15, RunPlan.afterSetUp((i & 1) != 0, (i & 2) != 0, (i & 4) != 0, (i & 8) != 0));
        }
    }
}
