/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

public class RadarNeedsTest {
    @Test
    public void theFirstPageAsksForTheFilesOnlyBesideAMakers360App() {
        assertEquals(RadarNeeds.FILES, RadarNeeds.atFirst(28, true).get(2));
        assertEquals(2, RadarNeeds.atFirst(28, false).size());
        assertEquals("Android 13 has no such permission", 2, RadarNeeds.atFirst(33, true).size());
        for (int sdk = 26; sdk < 36; sdk++) {
            assertFalse(RadarNeeds.atFirst(sdk, true).contains("android.permission.CAMERA"));
            assertFalse(RadarNeeds.atFirst(sdk, false).contains("android.permission.CAMERA"));
        }
    }
}
