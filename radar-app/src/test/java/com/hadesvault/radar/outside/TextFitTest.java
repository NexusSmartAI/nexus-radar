/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TextFitTest {
    @Test
    public void noTextIsSmallerThanTheLeast() {
        for (float least : new float[]{18, 27, 36, 54}) {
            for (int w = 64; w <= 1920; w += 64) {
                float usual = TextFit.usual(w, w * 3 / 5, least);
                assertTrue(usual >= least);
                for (float text = 10; text < 2000; text *= 1.3f) {
                    float size = TextFit.size(text, w, usual, least);
                    assertTrue(size == 0 || size >= least && size <= usual);
                    if (size > 0) assertTrue("it fits", text * size / usual <= w + 0.01f);
                }
            }
        }
    }

    @Test
    public void shrinksFirstAndThenGivesUp() {
        assertEquals(40, TextFit.size(200, 200, 40, 18), 0);
        assertEquals(20, TextFit.size(400, 200, 40, 18), 0);
        assertEquals("needs the brief text", 0, TextFit.size(500, 200, 40, 18), 0);
    }

    @Test
    public void widgetPictureIsDrawnInAnotherSize() {
        // 320 x 180 pixels in a frame of 180 dp height: one dp for each pixel.
        assertEquals(18, TextFit.inWidget(328, 278, 320, 180, 1), 0.01f);
        assertEquals("half as big, but not more than a sixth", 30, TextFit.inWidget(328, 143, 320, 180, 1), 0.01f);
        assertEquals("not known", 30, TextFit.inWidget(0, 0, 320, 180, 1), 0);
    }
}
