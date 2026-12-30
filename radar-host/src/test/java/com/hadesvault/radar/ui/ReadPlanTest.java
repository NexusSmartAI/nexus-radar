/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ReadPlanTest {
    private static String size(int w, int h, int roomW, int roomH) {
        long s = ReadPlan.size(w, h, roomW, roomH);
        return (s >> 32) + "x" + (int) s;
    }

    @Test
    public void readsWholePartsOfTheRealSize() {
        assertEquals("960x540", size(960, 540, 916, 515));
        assertEquals("never bigger than it is", "960x540", size(960, 540, 1138, 640));
        assertEquals("480x270", size(960, 540, 540, 300));
        assertEquals("160x90", size(960, 540, 162, 91));
        assertEquals("640x480", size(640, 480, 916, 515));
        assertEquals("0x0", size(960, 540, 0, 515));
    }

    @Test
    public void aSlowPlayerShowsFewerPictures() {
        ReadPlan p = new ReadPlan(80);
        assertTrue(p.due(1000));
        p.done(1000, 1005);
        assertFalse(p.due(1079));
        assertTrue(p.due(1080));
        p.done(2000, 2030);
        assertFalse(p.due(2119));
        assertTrue(p.due(2120));
        p.done(3000, 3500);
        assertTrue(p.due(3000 + ReadPlan.LONGEST_MS));
    }
}
