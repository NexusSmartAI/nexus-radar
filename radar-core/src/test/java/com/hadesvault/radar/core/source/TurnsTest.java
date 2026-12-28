/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TurnsTest {
    private final Turns turns = new Turns();
    private final int[] served = new int[4];

    /** All sources offer a picture every 40 ms; an answer takes 60 ms. */
    private void run(long from, long to, int... sources) {
        long busyUntil = from;
        for (long now = from; now < to; now += 10) {
            for (int s : sources) {
                if ((now / 10 + s) % 4 != 0) continue;
                turns.offered("cam:" + s, now);
                if (now < busyUntil || !turns.due("cam:" + s, now)) continue;
                served[s]++;
                busyUntil = now + 60;
                turns.finished(now, now + 60);
            }
        }
    }

    @Test
    public void sharesFairly() {
        run(0, 20_000, 0, 1, 2, 3);
        int least = Math.min(Math.min(served[0], served[1]), Math.min(served[2], served[3]));
        int most = Math.max(Math.max(served[0], served[1]), Math.max(served[2], served[3]));
        assertTrue(least + " to " + most, least > 20 && most - least <= 2);
    }

    @Test
    public void aSilentSourceDoesNotStopTheOthers() {
        run(0, 2_000, 0, 1);
        int before = served[0];
        run(2_000, 12_000, 0);
        assertTrue(served[0] - before > 40);
        assertEquals(60, turns.averageMs());
    }
}
