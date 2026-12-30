/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import com.hadesvault.radar.core.feature.Thresholds;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TrackerTest {
    private final Tracker tracker = new Tracker();
    private final PostProcess post = new PostProcess();

    private void see(long now, Detection... raw) {
        post.run(raw, raw.length, PostProcessTest.LABELS, 0.5f);
        tracker.update(post, now, Tracker.KEEP_MS, 0.5f);
    }

    private static Detection person(float x, float size) {
        return PostProcessTest.d(PostProcessTest.PERSON, 0.8f, x - size / 4, 0.9f - size, x + size / 4, 0.9f);
    }

    private static Detection small(float score) {
        Detection d = person(0.5f, 0.15f);
        d.score = score;
        return d;
    }

    @Test
    public void somethingUnsureNeedsASecondLook() {
        see(0, small(0.9f));
        assertFalse("small", tracker.tracks[0].confirmed);
        see(150);
        assertEquals("seen only once", 0, tracker.count);
        see(300, small(0.9f));
        see(450, small(0.9f));
        assertTrue(tracker.tracks[0].confirmed);
        tracker.clear();
        Detection near = person(0.5f, 0.5f);
        near.score = Tracker.SURE - 0.04f;
        see(600, near);
        assertFalse("near, but the detector is not sure", tracker.tracks[0].confirmed);
        assertTrue("drawn at once, but no alert", tracker.tracks[0].shown);
        tracker.clear();
        see(700, small(0.5f + Tracker.CLEAR / 2));
        assertFalse("not clear enough", tracker.tracks[0].shown);
        see(800, small(0.5f + Tracker.CLEAR / 2));
        assertTrue(tracker.tracks[0].shown);
    }

    @Test
    public void somethingNearAndSureIsShownAtOnce() {
        see(0, person(0.5f, 0.5f));
        assertTrue(tracker.tracks[0].confirmed);
        Detection train = person(0.5f, 0.6f);
        train.label = PostProcessTest.TRAIN;
        train.score = 0.79f;
        tracker.clear();
        see(100, train);
        assertEquals("walls look like trains", 0, tracker.count);
    }

    /** A weak answer keeps a known object alive, but never starts one. */
    @Test
    public void weakAnswersOnlyConfirm() {
        PostProcess weak = new PostProcess();
        weak.run(new Detection[]{small(0.35f)}, 1, PostProcessTest.LABELS, 0.3f);
        for (int i = 0; i < 5; i++) tracker.update(weak, i * 100, Tracker.KEEP_MS, 0.5f);
        assertEquals(0, tracker.count);
        see(600, small(0.6f));
        see(700, small(0.6f));
        for (int i = 0; i < 20; i++) tracker.update(weak, 800 + i * 100, Tracker.KEEP_MS, 0.5f);
        assertEquals(1, tracker.count);
        assertEquals(2700, tracker.tracks[0].lastMs);
    }

    @Test
    public void withoutAnyLookEverythingIsForgotten() {
        see(0, person(0.5f, 0.5f));
        assertFalse(tracker.forget(1000, 1000));
        assertTrue(tracker.forget(1001, 1000));
        assertEquals(0, tracker.count);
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
        tracker.update(one, 0, keep, 0.5f);
        tracker.update(one, 1800, keep, 0.5f);
        assertTrue(tracker.tracks[0].confirmed);
        PostProcess none = new PostProcess();
        tracker.update(none, 3600, keep, 0.5f);
        assertEquals("one miss", 1, tracker.count);
        tracker.tracks[0].lost = true;
        tracker.update(none, 3601, keep, 0.5f);
        assertEquals("one miss where the picture has changed", 0, tracker.count);
        tracker.update(one, 0, keep, 0.5f);
        tracker.tracks[0].lost = true;
        tracker.update(one, 1800, keep, 0.5f);
        assertFalse("seen again", tracker.tracks[0].lost);
        tracker.update(none, 3600, keep, 0.5f);
        assertEquals(1, tracker.count);
        tracker.update(none, 5400, keep, 0.5f);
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
        see(0, small(0.6f));
        Detection car = person(0.5f, 0.5f);
        car.label = PostProcessTest.CAR;
        see(100, car);
        assertEquals(1, tracker.count);
        assertEquals(Kind.VEHICLE, tracker.tracks[0].kind);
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
            old.update(post, i * 100, Tracker.KEEP_MS, 0.5f);
        }
        assertTrue(Math.abs(old.tracks[0].growth) < Thresholds.SLOW_GROWTH);
    }

    @Test
    public void forgetsEverythingAfterALongStop() {
        for (int i = 0; i < 4; i++) see(i * 100, person(0.5f, 0.4f));
        int id = tracker.tracks[0].id;
        see(10_000, person(0.5f, 0.4f));
        assertEquals(1, tracker.count);
        assertNotEquals("another object", id, tracker.tracks[0].id);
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

    private static Detection named(Kind kind, float size) {
        Detection d = person(0.5f, size);
        d.label = -1;
        d.kind = kind;
        return d;
    }

    @Test
    public void oneThingStaysOneAlsoWithAnotherName() {
        see(0, named(Kind.MOTORCYCLE, 0.5f));
        see(150, named(Kind.VEHICLE, 0.5f));
        see(300, named(Kind.VEHICLE, 0.5f));
        assertEquals(1, tracker.count);
        assertEquals(3, tracker.tracks[0].hits);
        assertEquals(Kind.VEHICLE_OR_CYCLE, tracker.tracks[0].kind);
        see(450, named(Kind.PERSON, 0.5f), named(Kind.VEHICLE, 0.5f));
        assertEquals("a person beside it is another one", 2, tracker.count);
    }

    /** The box of the rider alone is smaller. That is no movement. */
    @Test
    public void aRiderDoesNotSeemToGrow() {
        for (int i = 0; i < 10; i++) see(i * 150, named(i % 3 == 2 ? Kind.PERSON : Kind.MOTORCYCLE, i % 3 == 2 ? 0.42f : 0.5f));
        assertEquals(1, tracker.count);
        assertEquals(Kind.MOTORCYCLE, tracker.tracks[0].kind);
        assertEquals(0, tracker.tracks[0].growth, 0.02f);
    }

    private static final LabelMap ANIMALS = LabelMap.parse("person\nelephant\ncow");

    /** @param label 1: elephant, 2: cow */
    private Kind animal(int label, long now, float x) {
        Detection d = PostProcessTest.d(label, 0.88f, x, 0.2f, x + 0.3f, 0.9f);
        d.kind = ANIMALS.kind(label);
        post.run(new Detection[]{d}, 1, ANIMALS, 0.5f);
        tracker.update(post, now, 1500, 0.5f);
        assertEquals("never without a mark", 1, tracker.count);
        assertTrue(tracker.tracks[0].shown);
        return tracker.tracks[0].kind;
    }

    @Test
    public void aWallCalledElephantDoesNotStayAnAnimal() {
        long t = 0;
        for (; t < Track.ODD_MS; t += 500) assertEquals(Kind.ANIMAL, animal(1, t, 0.3f + t / 500 % 2 * 0.03f));
        for (; t < 60_000; t += 500) assertEquals("and stays an object", Kind.OBJECT, animal(1, t, 0.3f + t / 500 % 2 * 0.03f));
        assertFalse("and it warns of nothing", tracker.tracks[0].kind.moves());
        // Then it was one after all.
        for (float x = 0.3f; x < 0.6f; x += 0.05f, t += 500) animal(1, t, x);
        assertEquals(Kind.ANIMAL, tracker.tracks[0].kind);
    }

    @Test
    public void aRealAnimalKeepsItsMark() {
        for (long t = 0; t < 60_000; t += 500) assertEquals("one that walks", Kind.ANIMAL, animal(1, t, Math.abs(t / 500 % 60 - 30) * 0.02f));
        tracker.clear();
        for (long t = 60_000; t < 120_000; t += 500) assertEquals("a cow that lies there", Kind.ANIMAL, animal(2, t, 0.3f));
    }

    /** A rider who is only now and then seen with his motorcycle grows without a break, so that a warning comes as early as for a person. */
    @Test
    public void aWeakTwoWheelerDoesNotHoldUpAWarning() {
        for (int i = 0; i <= 25; i++) {
            Detection d = named(Kind.PERSON, 0.2f * (float) Math.exp(0.5 * i / 10));
            if (i % 5 < 3) d.cycle = Kind.MOTORCYCLE;
            see(i * 100, d);
        }
        assertEquals(1, tracker.count);
        assertEquals(Kind.MOTORCYCLE, tracker.tracks[0].kind);
        assertEquals(0.5f, tracker.tracks[0].growth, 0.1f);
    }

    @Test
    public void somethingWithoutANameIsNeverSureAtOnce() {
        Detection weak = named(Kind.OBJECT, 0.5f);
        weak.score = 0.55f;
        see(0, weak);
        assertEquals("a person with this score would be there", 0, tracker.count);
        see(0, named(Kind.OBJECT, 0.5f));
        assertEquals(1, tracker.count);
        assertFalse(tracker.tracks[0].confirmed);
        see(150, named(Kind.OBJECT, 0.5f));
        see(300, named(Kind.PERSON, 0.5f));
        assertEquals(1, tracker.count);
        assertEquals("now it has one", Kind.PERSON, tracker.tracks[0].kind);
    }
}
