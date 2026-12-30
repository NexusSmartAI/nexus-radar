/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.Arrays;

public class SpsTest {
    @Test
    public void readsTheSizeAndLeavesOutWhatIsNotSeen() {
        Sps s = Sps.read(FakeVideo.sps(1920, 1080));
        assertEquals(1920, s.width);
        assertEquals(1080, s.height);
        assertEquals(1088, s.codedHeight);
        assertEquals(0, s.top);
        assertEquals(0, s.reorder);
        assertFalse(s.fullRange);
        assertEquals(720, Sps.read(FakeVideo.sps(1280, 720)).height);
    }

    @Test
    public void brokenSettingsAreNoSettings() {
        byte[] good = FakeVideo.sps(1920, 1080);
        assertNull(Sps.read(null));
        assertNull(Sps.read(new byte[]{0x68, 1, 2, 3, 4, 5}));
        for (int n = 0; n < 8; n++) assertNull(Sps.read(Arrays.copyOf(good, n)));
        java.util.Random r = new java.util.Random(1);
        for (int i = 0; i < 2000; i++) {
            byte[] bad = new byte[20];
            r.nextBytes(bad);
            bad[0] = 0x67;
            Sps.read(bad); // Must not throw.
        }
    }
}
