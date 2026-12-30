/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.RateControl;
import com.hadesvault.radar.core.source.SourceState;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Stall detection, speed control and the state that the driver sees. */
public class WatchTest {
    private final StallWatch w = new StallWatch();

    @Test
    public void noticesMissingPictures() {
        assertEquals(StallWatch.State.STARTING, w.check(99_999, false));
        w.start(1000);
        assertEquals(StallWatch.State.STARTING, w.check(3000, false));
        assertEquals(StallWatch.State.NO_FRAMES, w.check(4001, false));
        w.frame(5000);
        assertEquals(StallWatch.State.RUNNING, w.check(6000, false));
        assertEquals(StallWatch.State.NO_FRAMES, w.check(6001, false));
        w.frame(6100);
        assertEquals(StallWatch.State.RUNNING, w.check(6200, false));
    }

    @Test
    public void noticesMissingAnswersWhilePicturesCome() {
        w.start(0);
        w.frame(9000);
        assertEquals("model still loads", StallWatch.State.STARTING, w.check(9000, true));
        w.ready(9000);
        assertEquals(StallWatch.State.STARTING, w.check(9500, true));
        w.frame(28_900);
        assertEquals("a busy player: still the first answer", StallWatch.State.STARTING, w.check(28_900, true));
        w.frame(29_100);
        assertEquals(StallWatch.State.NO_RESULTS, w.check(29_100, true));
        w.result(29_200);
        assertEquals(StallWatch.State.RUNNING, w.check(29_300, true));
        w.frame(30_300);
        assertEquals(StallWatch.State.NO_RESULTS, w.check(30_300, true));
    }

    @Test
    public void sharedDetectorMayAnswerLater() {
        w.resultLimit(3000);
        w.start(0);
        w.ready(0);
        w.result(1000);
        w.frame(3900);
        assertEquals(StallWatch.State.RUNNING, w.check(3900, true));
        w.frame(4001);
        assertEquals(StallWatch.State.NO_RESULTS, w.check(4001, true));
        assertEquals("pictures keep their limit", StallWatch.State.NO_FRAMES, w.check(5002, true));
    }

    @Test
    public void slowsDownWithTheProcessor() {
        RateControl r = new RateControl();
        assertTrue(r.due(0));
        r.finished(0, 10);
        assertFalse(r.due(79));
        assertTrue(r.due(80));
        for (int i = 0; i < 10; i++) r.finished(1000, 1300);
        assertEquals(300, r.averageMs(), 5);
        assertFalse(r.due(1450));
        assertTrue(r.due(1505));
    }

    @Test
    public void restingIsNeverAStall() {
        for (int took = 10; took < 3000; took += 10) {
            RateControl r = new RateControl();
            r.finished(0, took);
            long next = took;
            while (!r.due(next)) next++;
            // From one answer to the next: the rest and then the next detection, so "next" in all.
            assertTrue(took + " ms", next < r.stallMs());
            assertTrue("time is left for others", took <= RateControl.MIN_INTERVAL_MS || next >= 1.5 * took);
        }
    }

    @Test
    public void aLostCameraIsNotTakenBackWithoutATap() {
        assertTrue(SourceState.LOST.needsTap());
        assertTrue(SourceState.IN_USE.needsTap());
        assertTrue(SourceState.FAILED.needsTap());
        assertFalse(SourceState.OPENING.needsTap());
        assertFalse(SourceState.RUNNING.needsTap());
        for (SourceState s : SourceState.values()) {
            if (s.needsTap()) {
                assertTrue(Banner.of(s, null, StallWatch.State.STARTING, AlertLevel.NONE).canRetry());
            }
        }
    }

    @Test
    public void aLostScreenIsAskedForOnlyByATap() {
        Banner b = Banner.of(SourceState.SCREEN_TAKEN, Engine.State.READY, StallWatch.State.RUNNING, AlertLevel.NONE);
        assertEquals(Banner.SCREEN_TAKEN, b);
        assertTrue(b.asksScreen());
        assertFalse(b.canRetry());
        assertFalse(b.live());
    }

    @Test
    public void bannerIsHonest() {
        for (StallWatch.State flow : StallWatch.State.values()) {
            for (AlertLevel level : AlertLevel.values()) {
                Banner none = Banner.of(SourceState.RUNNING, null, flow, level);
                boolean stopped = flow == StallWatch.State.NO_FRAMES || flow == StallWatch.State.FROZEN;
                assertEquals(stopped ? Banner.CAMERA_STOPPED : Banner.NOT_AVAILABLE, none);
                assertFalse(none.live());
                // A frozen picture is the more urgent message, also when the detector works or has failed.
                assertEquals(stopped ? Banner.CAMERA_STOPPED : Banner.STOPPED,
                        Banner.of(SourceState.RUNNING, Engine.State.FAILED, flow, level));
                assertEquals(stopped ? Banner.CAMERA_STOPPED : Banner.DETECTION_OFF,
                        Banner.of(SourceState.RUNNING, Engine.State.SWITCHED_OFF, flow, level));
                for (Engine.State d : Engine.State.values()) {
                    assertEquals(stopped,
                            Banner.of(SourceState.RUNNING, d, flow, level) == Banner.CAMERA_STOPPED);
                }
                for (SourceState c : SourceState.values()) {
                    for (Engine.State d : Engine.State.values()) {
                        boolean good = c == SourceState.RUNNING && d == Engine.State.READY
                                && flow == StallWatch.State.RUNNING;
                        assertEquals(good, Banner.of(c, d, flow, level).live());
                    }
                }
            }
        }
        assertEquals(Banner.DANGER, Banner.of(SourceState.RUNNING, Engine.State.READY,
                StallWatch.State.RUNNING, AlertLevel.DANGER));
        assertEquals(Banner.TOO_SLOW, Banner.of(SourceState.RUNNING, Engine.State.READY,
                StallWatch.State.TOO_SLOW, AlertLevel.DANGER));
        assertEquals(Banner.STOPPED, Banner.of(SourceState.RUNNING, Engine.State.READY,
                StallWatch.State.NO_RESULTS, AlertLevel.DANGER));
        assertEquals(Banner.SELDOM, Banner.of(SourceState.RUNNING, Engine.State.READY,
                StallWatch.State.SELDOM, AlertLevel.DANGER));
        assertFalse("nothing to try again", Banner.SELDOM.canRetry());
    }
}
