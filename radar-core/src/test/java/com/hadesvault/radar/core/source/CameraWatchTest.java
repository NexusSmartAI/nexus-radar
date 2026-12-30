/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CameraWatchTest {
    private final CameraWatch watch = new CameraWatch();

    private void all(boolean busy, long now, String... ids) {
        for (String id : ids) {
            if (busy) watch.busy(id, now);
            else watch.free(id, now);
        }
    }

    @Test
    public void aCrashAfterOurOpeningIsSeen() {
        all(false, 0, "0", "8", "9");
        watch.busy("0", 10); // The 360 app.
        watch.opening("8", 5000);
        watch.busy("8", 5100);
        all(true, 6000, "0", "8", "9");
        assertFalse(watch.free("0", 6300));
        assertFalse(watch.free("8", 6310));
        assertTrue(watch.free("9", 6320));
        assertTrue(watch.crashed());
        assertFalse("once", watch.free("9", 6330));
    }

    @Test
    public void aCrashThatIsNotOursOrTooSlowDoesNotCount() {
        all(false, 0, "0", "1");
        all(true, 5000, "0", "1");
        all(false, 5300, "0", "1");
        assertFalse("we opened nothing", watch.crashed());
        watch.opening("1", 10_000);
        all(true, 10_100, "0", "1");
        all(false, 12_000, "0", "1");
        assertFalse("another app was only there for some time", watch.crashed());
        watch.closed("1", 12_000);
        all(true, 20_000, "0", "1");
        all(false, 20_300, "0", "1");
        assertFalse("long after our closing", watch.crashed());
    }

    @Test
    public void ourOnlyCameraOpenedAndClosedIsNoCrash() {
        watch.free("0", 0);
        watch.opening("0", 100);
        watch.busy("0", 200);
        watch.closed("0", 600);
        assertFalse(watch.free("0", 700));
        assertFalse(watch.crashed());
    }

    @Test
    public void othersAreNotOurOwnOnes() {
        all(false, 0, "0", "1", "2");
        assertFalse(watch.others(0));
        watch.opening("0", 100);
        watch.busy("0", 200);
        assertFalse(watch.others(300));
        watch.host("1");
        watch.busy("1", 300);
        assertFalse(watch.others(300));
        watch.busy("2", 400);
        assertTrue(watch.others(400));
        watch.free("2", 500);
        watch.closed("0", 1000);
        assertFalse("Android is slow to tell", watch.others(2000));
        assertTrue("but then it is another app", watch.others(1001 + CameraWatch.OWN_MS));
    }
}
