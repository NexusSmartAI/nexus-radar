/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;

public class RecorderCauseTest {
    private static final long MUCH = 10L << 30, LITTLE = 200L << 20;

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void eachReasonHasItsRule() {
        assertEquals(RecorderCause.PAUSED, RecorderCause.of(false, 4000, 900_000, MUCH, false));
        assertEquals(RecorderCause.PAUSED, RecorderCause.of(false, 59_000, 900_000, MUCH, false));
        assertEquals("nobody knows", RecorderCause.NONE, RecorderCause.of(false, 61_000, 900_000, MUCH, false));
        assertEquals("a recorder keeps its stick nearly full", RecorderCause.PAUSED, RecorderCause.of(false, 4000, 900_000, LITTLE, false));
        assertEquals(RecorderCause.FULL, RecorderCause.of(false, 11_000, 900_000, LITTLE, false));
        assertEquals(RecorderCause.FULL, RecorderCause.of(false, -1, 900_000, LITTLE, false));
        assertEquals("not known", RecorderCause.NONE, RecorderCause.of(false, 90_000, 900_000, -1, false));
        assertEquals(RecorderCause.EMPTY, RecorderCause.of(false, -1, 5000, LITTLE, true));
        assertEquals(RecorderCause.NONE, RecorderCause.of(false, -1, 45_000, MUCH, false));
        assertEquals(RecorderCause.NOT_STARTED, RecorderCause.of(false, -1, 45_001, MUCH, false));
        assertEquals(RecorderCause.STICK_BUSY, RecorderCause.of(true, 4000, 900_000, LITTLE, true));
    }

    /** The app that copies may have been ended in the middle of it. */
    @Test
    public void anOldMarkOfACopySaysNothing() throws Exception {
        long now = 1_800_000_000_000L;
        assertFalse(CopyMark.fresh(folder.getRoot(), now));
        File mark = folder.newFile("copy.on");
        assertTrue(mark.setLastModified(now - 5000));
        assertTrue(CopyMark.fresh(folder.getRoot(), now));
        assertTrue("one file can hold up the copy for long", CopyMark.fresh(folder.getRoot(), now + 60_000));
        assertFalse(CopyMark.fresh(folder.getRoot(), now + 100_000));
        assertFalse("the clock was set back", CopyMark.fresh(folder.getRoot(), now - 100_000));
    }
}
