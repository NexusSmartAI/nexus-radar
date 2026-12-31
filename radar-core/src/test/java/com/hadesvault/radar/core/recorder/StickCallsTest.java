/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class StickCallsTest {
    private long now = 5000;
    private StickCalls calls;
    private final List<Long> waited = new ArrayList<>();

    /** Between the call and its sign of life the one who watches would take the thread for one that hangs in the decoder. */
    @Test
    public void itStillWaitsWhileTheTimeIsTold() {
        calls = new StickCalls(new RecorderLoop.Sticks() {
            @Override
            public boolean allowed() {
                return true;
            }

            @Override
            public List<File> roots() {
                assertTrue(calls.waits());
                now += 900;
                return Collections.emptyList();
            }
        }, new RecorderLoop.Time() {
            @Override
            public long now() {
                return now;
            }

            @Override
            public long wall() {
                return now;
            }

            @Override
            public void sleep(long ms) {
            }
        }, took -> {
            assertTrue("still in the call", calls.waits());
            waited.add(took);
        });
        calls.roots();
        assertEquals(Collections.singletonList(900L), waited);
        assertFalse(calls.waits());
    }
}
