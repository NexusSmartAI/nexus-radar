/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import com.hadesvault.radar.core.feature.Thresholds;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TrackerTest {
    private final Tracker tracker = new Tracker();
    private final PostProcess post = new PostProcess();

    private void see(long now, Detection... raw) {
        post.run(raw, raw.length, PostProcessTest.LABELS, 0.5f);
        tracker.update(post, now, Tracker.KEEP_MS);
    }

    private static Detection person(float x, float size) {
        return PostProcessTest.d(PostProcessTest.PERSON, 0.8f, x - size / 4, 0.9f - size, x + size / 4, 0.9f);
    }

    @Test
    public void oneFalseFrameIsForgotten() {
        see(0, person(0.5f, 0.5f));
        assertFalse(tracker.tracks[0].confirmed);
        see(100);
        assertEquals(0, tracker.count);
        see(200, person(0.5f, 0.5f));
        assertFalse(tracker.tracks[0].confirmed);
    }

    @Test
    public void confirmsAfterThreeHitsOrTwoSlowOnes() {
        see(0, person(0.5f, 0.5f));
        see(100, person(0.5f, 0.5f));
        assertFalse(tracker.tracks[0].confirmed);
        see(200, person(0.5f, 0.5f));
        assertTrue(tracker.tracks[0].confirmed);

        Tracker slow = new Tracker();
        slow.update(post, 0, Tracker.KEEP_MS);
        slow.update(post, 500, Tracker.KEEP_MS);
        assertTrue(slow.tracks[0].confirmed);
    }

    @Test
    public void keepsTheIdWhileMovingAndThroughAShortGap() {
        for (int i = 0; i < 5; i++) see(i * 100, person(0.3f + i * 0.03f, 0.4f));
        int id = tracker.tracks[0].id;
        see(500);
        see(800);
        assertEquals(1, tracker.count);
        see(900, person(0.45f, 0.4f));
        assertEquals(1, tracker.count);
        assertEquals(id, tracker.tracks[0].id);
        see(1700);
        assertEquals(0, tracker.count);
    }

    @Test
    public void aSlowDetectorStillConfirmsAndForgets() {
        PostProcess one = new PostProcess();
        one.run(new Detection[]{person(0.5f, 0.5f)}, 1, PostProcessTest.LABELS, 0.5f);
        long keep = 1800 * 3 / 2;
        tracker.update(one, 0, keep);
        tracker.update(one, 1800, keep);
        assertTrue(tracker.tracks[0].confirmed);
        PostProcess none = new PostProcess();
        tracker.update(none, 3600, keep);
        assertEquals("one miss", 1, tracker.count);
        tracker.update(none, 5400, keep);
        assertEquals(0, tracker.count);
    }

    @Test
    public void followsTwoPeople() {
        for (int i = 0; i < 4; i++) see(i * 100, person(0.2f + i * 0.02f, 0.4f), person(0.8f - i * 0.02f, 0.4f));
        assertEquals(2, tracker.count);
        assertTrue(tracker.tracks[0].confirmed && tracker.tracks[1].confirmed);
        assertEquals(3, tracker.tracks[0].id + tracker.tracks[1].id);
    }

    @Test
    public void followsAFastSmallObject() {
        // No overlap from frame to frame, but near and of the same size.
        see(0, person(0.30f, 0.2f));
        see(100, person(0.385f, 0.2f));
        assertEquals(1, tracker.count);
        assertEquals(2, tracker.tracks[0].hits);
    }

    @Test
    public void anotherKindIsAnotherObject() {
        see(0, person(0.5f, 0.5f));
        Detection car = person(0.5f, 0.5f);
        car.label = PostProcessTest.CAR;
        see(100, car);
        assertEquals(1, tracker.count);
        assertEquals(Kind.CAR, tracker.tracks[0].kind);
        assertEquals(1, tracker.tracks[0].hits);
    }

    @Test
    public void measuresGrowth() {
        // 50 % in a second, seen ten times a second.
        for (int i = 0; i <= 25; i++) see(i * 100, person(0.5f, 0.2f * (float) Math.exp(0.5 * i / 10)));
        assertEquals(0.5f, tracker.tracks[0].growth, 0.1f);
        Tracker old = new Tracker();
        for (int i = 0; i <= 25; i++) {
            Detection d = person(0.5f, i % 2 == 0 ? 0.4f : 0.42f); // Trembling box.
            post.run(new Detection[]{d}, 1, PostProcessTest.LABELS, 0.5f);
            old.update(post, i * 100, Tracker.KEEP_MS);
        }
        assertTrue(Math.abs(old.tracks[0].growth) < Thresholds.SLOW_GROWTH);
    }

    @Test
    public void forgetsEverythingAfterALongStop() {
        for (int i = 0; i < 4; i++) see(i * 100, person(0.5f, 0.4f));
        see(10_000, person(0.5f, 0.4f));
        assertEquals(1, tracker.count);
        assertFalse(tracker.tracks[0].confirmed);
    }

    @Test
    public void neverHoldsMoreThanItsLimit() {
        for (int round = 0; round < 5; round++) {
            Detection[] many = new Detection[40];
            for (int i = 0; i < 40; i++) {
                float x = (i % 10) * 0.1f;
                float y = (i / 10) * 0.2f + round % 2 * 0.1f;
                many[i] = PostProcessTest.d(0, 0.9f, x, y, x + 0.05f, y + 0.05f);
            }
            see(round * 100, many);
            assertTrue(tracker.count <= Tracker.MAX);
        }
    }
}
