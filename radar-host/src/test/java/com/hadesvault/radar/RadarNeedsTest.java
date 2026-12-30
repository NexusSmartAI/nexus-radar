/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RadarNeedsTest {
    @Test
    public void theFirstPageAsksForTheFilesOnlyBesideAMakers360App() {
        assertEquals(RadarNeeds.FILES, RadarNeeds.atFirst(28, true).get(2));
        assertEquals(2, RadarNeeds.atFirst(28, false).size());
        // Android 13 has another one for it. Without it no video of another app can be read.
        assertEquals("android.permission.READ_MEDIA_VIDEO", RadarNeeds.atFirst(33, true).get(2));
        assertEquals("android.permission.READ_MEDIA_VIDEO", RadarNeeds.atFirst(35, true).get(3));
        for (int sdk = 26; sdk <= 32; sdk++) {
            assertEquals("one tap, one question", 3, RadarNeeds.atFirst(sdk, true).size());
            assertEquals("android.permission.READ_EXTERNAL_STORAGE", RadarNeeds.atFirst(sdk, true).get(2));
        }
        for (int sdk = 26; sdk < 37; sdk++) assertEquals("nothing chosen yet", 2, RadarNeeds.atFirst(sdk, false).size());
        for (int sdk = 26; sdk < 36; sdk++) {
            assertFalse(RadarNeeds.atFirst(sdk, true).contains("android.permission.CAMERA"));
            assertFalse(RadarNeeds.atFirst(sdk, false).contains("android.permission.CAMERA"));
        }
    }

    /** Views of the recorder and a camera beside them, for example one on USB: each needs its own permission. */
    @Test
    public void whatIsChosenIsAskedForAndNothingElse() {
        for (int sdk = 26; sdk < 37; sdk++) {
            String files = sdk < 33 ? "android.permission.READ_EXTERNAL_STORAGE" : "android.permission.READ_MEDIA_VIDEO";
            String camera = "android.permission.CAMERA";
            assertEquals("only the speed", 2, RadarNeeds.chosen(sdk, false, false).size());
            java.util.List<String> both = RadarNeeds.chosen(sdk, true, true);
            assertTrue(sdk + "", both.contains(camera));
            assertEquals("the last one counts, see LivePage", files, both.get(both.size() - 1));
            assertFalse(RadarNeeds.chosen(sdk, true, false).contains(camera));
            assertFalse(RadarNeeds.chosen(sdk, false, true).contains(files));
        }
    }
}
