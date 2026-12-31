/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.recorder.RecorderCause;

import org.junit.Test;

public class BannerTest {
    @Test
    public void eachReasonOfTheRecorderHasItsOwnState() {
        for (RecorderCause why : RecorderCause.values()) {
            Banner b = Banner.NOT_RECORDING.because(why);
            assertFalse(b.live());
            assertTrue("no fault of the detector", b.compareTo(Banner.NOT_AVAILABLE) < 0);
            if (why == RecorderCause.NONE) assertEquals(Banner.NOT_RECORDING, b);
            else assertNotEquals(Banner.NOT_RECORDING, b);
        }
    }

    /** What is live stays live, and a missing stick is no slow one. */
    @Test
    public void onlyAViewWithoutPicturesGetsAReason() {
        for (RecorderCause why : RecorderCause.values()) {
            for (Banner b : new Banner[]{Banner.WATCHING, Banner.DANGER, Banner.NO_STICK, Banner.CAMERA_BLOCKED}) {
                assertEquals(b, b.because(why));
            }
        }
        assertEquals("the last state stays while the stick does not answer", Banner.STICK_SLOW,
                Banner.CAMERA_STOPPED.because(RecorderCause.STICK_SLOW));
        assertEquals(Banner.CAMERA_STOPPED, Banner.CAMERA_STOPPED.because(RecorderCause.PAUSED));
    }
}
