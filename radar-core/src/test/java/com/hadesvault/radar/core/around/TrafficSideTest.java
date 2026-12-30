/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class TrafficSideTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void whatWasToldIsReadAgain() throws IOException {
        File f = new File(folder.getRoot(), "side");
        assertEquals(Traffic.UNKNOWN, TrafficSide.read(f));
        TrafficSide.write(f, Traffic.UNKNOWN);
        assertFalse("nothing new, nothing written", f.exists());
        for (Traffic t : new Traffic[]{Traffic.LEFT_HAND, Traffic.RIGHT_HAND, Traffic.UNKNOWN}) {
            TrafficSide.write(f, t);
            assertEquals(t, TrafficSide.read(f));
        }
    }

    @Test
    public void aBrokenFileSaysNothing() throws IOException {
        File f = folder.newFile();
        for (String s : new String[]{"", "LEFT", "LEFT_HAND ", "LEFT_HANDLEFT_HANDLEFT_HAND"}) {
            Files.write(f.toPath(), s.getBytes(StandardCharsets.UTF_8));
            assertEquals(s, Traffic.UNKNOWN, TrafficSide.read(f));
        }
        assertEquals(Traffic.UNKNOWN, TrafficSide.read(folder.getRoot()));
        TrafficSide.write(folder.getRoot(), Traffic.LEFT_HAND);
    }
}
