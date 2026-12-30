/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.Arrays;

public class HevcSpsTest {
    @Test
    public void readsTheSizeAndLeavesOutWhatIsNotSeen() {
        Sps s = HevcSps.read(FakeVideo.sps265(1920, 1080));
        assertEquals(Codec.H265, s.codec);
        assertEquals(1920, s.width);
        assertEquals(1080, s.height);
        assertEquals(1080, s.codedHeight);
        assertEquals(0, s.reorder);
        s = HevcSps.read(FakeVideo.sps265(1278, 718));
        assertEquals(1278, s.width);
        assertEquals(718, s.height);
        assertEquals(720, s.codedHeight);
    }

    /** From a common encoder. */
    @Test
    public void readsSettingsOfARealEncoder() {
        String hex = "42010101600000030090000003000003007 8a003c08010e5966669 24caae68080000003008000000c04".replace(" ", "");
        Sps s = HevcSps.read(bytes(hex));
        assertNotNull(s);
        assertEquals(1920, s.width);
        assertEquals(1080, s.height);
    }

    private static byte[] bytes(String hex) {
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        return out;
    }

    @Test
    public void brokenSettingsAreNoSettings() {
        byte[] good = FakeVideo.sps265(1920, 1080);
        assertNull(HevcSps.read(null));
        assertNull(HevcSps.read(FakeVideo.sps(1920, 1080)));
        for (int n = 0; n < 16; n++) assertNull(HevcSps.read(Arrays.copyOf(good, n)));
        java.util.Random r = new java.util.Random(1);
        for (int i = 0; i < 2000; i++) {
            byte[] bad = new byte[40];
            r.nextBytes(bad);
            bad[0] = 0x42;
            HevcSps.read(bad); // Must not throw.
        }
    }
}
