/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class VideoClockTest {
    @Test
    public void theFastestPictureFixesTheClock() {
        VideoClock c = new VideoClock();
        c.restart(1_000_000);
        // Read long after it was written, as at the start in the middle of a video.
        c.arrived(90_000, 50_000, 1_003_000);
        c.arrived(180_000, 50_010, 1_003_010);
        c.arrived(270_000, 50_020, 1_003_020);
        assertEquals(50_020, c.taken(270_000));
        assertEquals(48_020, c.taken(90_000));
        // A slow stick: the picture is 700 ms older than its arrival tells.
        c.arrived(360_000, 51_720, 1_004_720);
        assertEquals(51_020, c.taken(360_000));
        assertEquals(20, c.hiddenMs());
        c.restart(VideoName.UNKNOWN);
        c.arrived(0, 60_000, 5);
        assertEquals(60_000, c.taken(0));
        assertEquals(VideoClock.UNKNOWN, c.hiddenMs());
    }

    @Test
    public void aClockThatWasSetIsNotBelieved() {
        VideoClock c = new VideoClock();
        c.restart(1_000_000);
        c.arrived(0, 0, 900_000_000);
        assertEquals(VideoClock.UNKNOWN, c.hiddenMs());
    }
}
