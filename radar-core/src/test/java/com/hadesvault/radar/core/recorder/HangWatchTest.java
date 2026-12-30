/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HangWatchTest {
    private final HangWatch watch = new HangWatch();

    @Test
    public void onlyAThreadWithoutASignOfLifeHangs() {
        for (int s = 0; s < 60; s++) assertFalse(watch.hangs(s * 1000, s * 1000));
        for (int s = 60; s <= 65; s++) assertFalse(watch.hangs(59_000, s * 1000));
        assertTrue(watch.hangs(59_000, 66_000));
    }

    /** The time awake stands still in the night; the last sign of life is then hours old, and nothing hangs. */
    @Test
    public void aNightIsNoHang() {
        assertFalse(watch.hangs(10_000, 10_000));
        assertFalse(watch.hangs(10_000, 11_000));
        assertFalse(watch.hangs(8 * 3_600_000L, 12_000));
    }
}
