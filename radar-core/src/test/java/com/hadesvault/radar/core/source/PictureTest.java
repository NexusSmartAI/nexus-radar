/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Angles and picture sizes. */
public class PictureTest {
    @Test
    public void turns() {
        assertEquals(0, Geometry.sensorTurn(0, 0, 0, false));
        assertEquals(90, Geometry.sensorTurn(90, 0, 0, false));
        assertEquals(0, Geometry.sensorTurn(90, 90, 0, false));
        assertEquals(270, Geometry.sensorTurn(0, 90, 0, false));
        assertEquals(0, Geometry.sensorTurn(270, 90, 0, true));
        assertEquals(180, Geometry.sensorTurn(0, 0, 180, false));
        assertEquals(270, Geometry.sensorTurn(0, 0, 90, true));
        assertTrue(Geometry.mirrored(true, false));
        assertFalse(Geometry.mirrored(true, true));
    }

    @Test
    public void fits() {
        assertEquals(800L << 32 | 450, Geometry.fit(1280, 720, 800, 480));
        assertEquals(640L << 32 | 480, Geometry.fit(640, 480, 800, 480));
        assertEquals(270L << 32 | 480, Geometry.fit(720, 1280, 800, 480));
        assertEquals(0, Geometry.fit(0, 480, 800, 480));
    }

    @Test
    public void picksSizes() {
        int[] s = {1920, 1080, 640, 480, 1280, 720, 320, 240, 640, 360};
        assertEquals(4, SizePicker.preview(s));
        assertEquals(8, SizePicker.analysis(s, 1280, 720));
        assertEquals(2, SizePicker.analysis(s, 1024, 768));
        assertEquals(2, SizePicker.preview(new int[]{3840, 2160, 1920, 1080}));
        assertEquals(-1, SizePicker.preview(new int[0]));
        assertEquals(-1, SizePicker.analysis(new int[0], 4, 3));
        assertEquals("nearest shape", 0, SizePicker.analysis(new int[]{640, 480, 1920, 480}, 720, 576));
    }
}
