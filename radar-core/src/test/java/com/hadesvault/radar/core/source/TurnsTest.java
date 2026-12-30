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
    public void theLargeViewComesInBetweenAndTheOthersLoseNothing() {
        run(0, 20_000, 0, 1, 2, 3);
        int[] before = served.clone();
        turns.watched("cam:2");
        run(20_000, 40_000, 0, 1, 2, 3);
        assertTrue(java.util.Arrays.toString(served), served[2] - before[2] > 1.5 * before[2]);
        for (int i : new int[]{0, 1, 3}) {
            assertTrue(i + ": " + java.util.Arrays.toString(served), served[i] - before[i] >= 0.65 * before[i]);
        }
        turns.watched(null);
        before = served.clone();
        run(40_000, 60_000, 0, 1, 2, 3);
        assertTrue("as before", Math.abs(served[2] - before[2] - (served[1] - before[1])) <= 2);
    }

    /** Cheap work: each of four views gets its picture nearly as often as one alone. */
    @Test
    public void fourViewsDoNotShareTheShortestPause() {
        int n = 0;
        long free = 0;
        for (long now = 0; now < 10_000; now += 5) {
            for (int s = 0; s < 4; s++) {
                if (now % 45 != s * 5) continue;
                turns.offered("cam:" + s, now);
                if (now < free || !turns.due("cam:" + s, now)) continue;
                n++;
                free = now + 4;
                turns.finished(now, free);
            }
        }
        assertTrue("" + n, n >= 4 * 50 && n <= 4 * 125);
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
