/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import static org.junit.Assert.assertEquals;

import com.hadesvault.radar.core.Outage;

import org.junit.Test;

/** The words of the notification must never promise more than there is. */
public class FaceTest {
    @Test
    public void itOnlySaysRunningWhenEachSideHasHadAnAnswer() {
        assertEquals(Notices.Face.STARTING, Notices.Face.of(Outage.State.STARTING, true));
        assertEquals(Notices.Face.STARTING, Notices.Face.of(Outage.State.NONE, true));
        assertEquals(Notices.Face.RUNNING, Notices.Face.of(Outage.State.NONE, false));
        assertEquals(Notices.Face.NO_PICTURES, Notices.Face.of(Outage.State.NO_PICTURES, true));
        assertEquals(Notices.Face.NO_PICTURES, Notices.Face.of(Outage.State.NO_PICTURES, false));
        assertEquals("it tries again", Notices.Face.NOT_WATCHED, Notices.Face.of(Outage.State.NOT_WATCHED, true));
    }
}
