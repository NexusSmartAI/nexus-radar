/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.ComponentCallbacks2;

import org.junit.Test;

public class MemoryCareTest {
    private final MemoryCare care = new MemoryCare();

    @Test
    public void hiddenPagesAreNoLackOfMemory() {
        assertFalse(care.trim(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN, 0));
        assertFalse(care.trim(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE, 0));
        assertEquals(0, care.rounds());
        assertEquals(1, care.part(1));
    }

    @Test
    public void cachesGoFirstAndSmallPicturesComeLast() {
        assertTrue(care.trim(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW, 1000));
        assertEquals(1, care.rounds());
        assertEquals(1, care.part(1000));
        assertTrue(care.trim(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL, 2000));
        assertEquals(2, care.rounds());
        assertEquals(2, care.part(2000));
        assertEquals("big again after a minute", 1, care.part(2000 + MemoryCare.TIGHT_MS));
    }
}
