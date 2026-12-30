/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.car.Attention;
import com.hadesvault.radar.core.car.Turn;
import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

import java.util.EnumMap;
import java.util.Map;

public class LookPlanTest {
    private static final Place[] FOUR = {Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT};

    /** Four views with 15 pictures a second for a minute. */
    private static final class Run {
        final Map<Place, Integer> looks = new EnumMap<>(Place.class);
        final Map<Place, Long> last = new EnumMap<>(Place.class);
        long longest;
        long worked;
        int all;

        Run(LookPlan plan, int took, int threads, Place[] views, Place busy, Place dead) {
            this(plan, took, threads, views, busy, dead, false);
        }

        /** @param crowd something near moves in every view, all the time */
        Run(LookPlan plan, int took, int threads, Place[] views, Place busy, Place dead, boolean crowd) {
            long free = 0;
            for (long now = 0; now < 60_000; now += 5) {
                for (int i = 0; i < views.length; i++) {
                    Place p = views[i];
                    if (now % 65 != i * 15 || p == dead) continue;
                    plan.offered(p.name(), p, now);
                    if (crowd) plan.moved(p.name(), now);
                    if (p == busy || crowd) plan.found(p.name(), true, true);
                    if (now < free || !plan.due(p.name(), now)) continue;
                    if (last.containsKey(p)) longest = Math.max(longest, now - last.get(p));
                    last.put(p, now);
                    looks.merge(p, 1, Integer::sum);
                    all++;
                    free = now + took;
                    worked += (long) took * threads;
                    plan.finished(now, free, (long) took * threads, threads);
                }
            }
        }

        int of(Place p) {
            return looks.getOrDefault(p, 0);
        }
    }

    private static LookPlan plan(float kmh, boolean reversing) {
        LookPlan p = new LookPlan(8);
        p.motion(new Motion(kmh, Motion.Choice.NONE), reversing);
        return p;
    }

    @Test
    public void nobodyIsForgottenAndTheRestStaysFree() {
        for (int took : new int[]{40, 80, 120, 200, 260}) {
            for (float kmh : new float[]{0, 15, 60}) {
                Run r = new Run(plan(kmh, false), took, 4, FOUR, Place.FRONT, null);
                String at = took + " ms, " + kmh + " km/h: ";
                assertTrue(at + r.longest, r.longest <= LookPlan.LONGEST_MS + 4 * (took * 5 / 4 + 70));
                assertTrue(at + "share", r.worked <= 0.41 * 8 * 60_000);
                assertTrue(at + r.all, r.all <= 600);
                assertEquals(4, r.looks.size());
            }
        }
    }

    @Test
    public void theImportantViewsComeFirst() {
        Run back = new Run(plan(3, true), 100, 4, FOUR, null, null);
        assertTrue(back.of(Place.REAR) > back.of(Place.LEFT));
        assertTrue(back.of(Place.LEFT) > back.of(Place.FRONT));
        Run fast = new Run(plan(70, false), 100, 4, FOUR, null, null);
        assertTrue(fast.of(Place.FRONT) > 1.5 * fast.of(Place.REAR));
        Run near = new Run(plan(0, false), 100, 4, FOUR, Place.LEFT, null);
        assertTrue(near.of(Place.LEFT) > 1.5 * near.of(Place.RIGHT));
    }

    /** The first one gets clearly more looks, also when everything is near and moves, and no other one is forgotten. */
    private static void leads(LookPlan plan, Place first, int took, boolean crowd) {
        Run r = new Run(plan, took, 2, FOUR, null, null, crowd);
        String at = first + ", " + took + " ms, crowd " + crowd + ": " + r.looks + ", longest " + r.longest;
        for (Place p : FOUR) {
            if (p != first) assertTrue(at, r.of(first) >= 1.5 * r.of(p));
            assertTrue(at, r.of(p) >= 40);
        }
        assertTrue(at, r.longest <= LookPlan.LONGEST_MS + 3 * (took + 80));
    }

    @Test
    public void reversingAndTheSignalDecideAlsoInACrowd() {
        for (int took : new int[]{40, 80, 120, 180}) {
            for (boolean crowd : new boolean[]{false, true}) {
                leads(plan(3, true), Place.REAR, took, crowd);
                for (float kmh : new float[]{0, 15, 60}) {
                    LookPlan left = plan(kmh, false);
                    left.attention(Attention.of(Turn.LEFT, false));
                    leads(left, Place.LEFT, took, crowd);
                }
                LookPlan both = plan(3, true);
                both.attention(Attention.of(Turn.RIGHT, true));
                leads(both, Place.REAR, took, crowd);
            }
        }
    }

    /** On a hot or busy player every view is always too late, and still the first one is looked at every second time. */
    @Test
    public void theFirstViewStaysFirstOnASlowPlayer() {
        for (int took : new int[]{260, 300, 400, 600}) {
            LookPlan right = plan(20, false);
            right.attention(Attention.of(Turn.RIGHT, false));
            for (LookPlan p : new LookPlan[]{plan(3, true), right}) {
                Place first = p == right ? Place.RIGHT : Place.REAR;
                Run r = new Run(p, took, 2, FOUR, null, null);
                String at = took + " ms: " + r.looks;
                for (Place o : FOUR) if (o != first) assertTrue(at, r.of(first) >= 2.5 * r.of(o) && r.of(o) >= 10);
                assertTrue(at + r.longest, r.longest <= 6 * (took + 80));
            }
        }
    }

    @Test
    public void whileNobodyKnowsTheSideBothAreLookedAtMoreOften() {
        Run usual = new Run(plan(60, false), 100, 2, FOUR, null, null);
        LookPlan p = plan(60, false);
        p.attention(Attention.of(Turn.ON, false));
        Run on = new Run(p, 100, 2, FOUR, null, null);
        assertTrue(on.of(Place.LEFT) > 1.2 * usual.of(Place.LEFT));
        assertTrue(on.of(Place.RIGHT) > 1.2 * usual.of(Place.RIGHT));
        assertTrue("the way ahead stays as important", on.of(Place.FRONT) >= 0.9 * on.of(Place.LEFT));
    }

    @Test
    public void theLargeViewIsLookedAtMoreOften() {
        Run usual = new Run(plan(0, false), 100, 2, FOUR, null, null);
        LookPlan p = plan(0, false);
        p.watched(Place.LEFT.name());
        Run r = new Run(p, 100, 2, FOUR, null, null);
        assertTrue(r.looks.toString(), r.of(Place.LEFT) > 1.5 * usual.of(Place.LEFT));
        LookPlan back = plan(3, true);
        back.watched(Place.LEFT.name());
        r = new Run(back, 100, 2, FOUR, null, null, true);
        assertTrue("reversing is still the first: " + r.looks, r.of(Place.REAR) >= 1.5 * r.of(Place.LEFT));
    }

    @Test
    public void aSilentViewHoldsUpNobody() {
        Run all = new Run(plan(20, false), 100, 4, FOUR, null, Place.REAR);
        assertEquals(0, all.of(Place.REAR));
        assertTrue(all.of(Place.FRONT) > 100);
        assertTrue(all.longest < 1000);
    }

    /** All four views come out of one video, always in the same order, and only now and then. */
    @Test
    public void rarePicturesAreSharedOutFairly() {
        LookPlan p = plan(20, false);
        int[] looks = new int[4];
        for (long now = 0; now < 60_000; now += 700) {
            boolean busy = false;
            for (int i = 0; i < 4; i++) {
                p.offered(FOUR[i].name(), FOUR[i], now);
                if (busy || !p.due(FOUR[i].name(), now)) continue;
                busy = true;
                looks[i]++;
                p.finished(now, now + 100, 400, 4);
            }
        }
        for (int n : looks) assertTrue(java.util.Arrays.toString(looks), n >= 15);
    }

    @Test
    public void movementAsksForALookAtOnce() {
        LookPlan p = plan(0, false);
        p.offered("a", Place.LEFT, 0);
        assertTrue(p.due("a", 0));
        p.finished(0, 50, 100, 2);
        p.offered("a", Place.LEFT, 400);
        assertFalse("nothing new", p.due("a", 400));
        p.moved("a", 400);
        assertTrue(p.due("a", 400));
        assertFalse("unknown", p.due("b", 400));
    }

    @Test
    public void restsLongerWhenItWorksMore() {
        LookPlan p = plan(0, true);
        p.offered("a", Place.REAR, 0);
        assertTrue(p.due("a", 0));
        // 2 seconds of work on 8 cores with a share of 0.4: 625 ms.
        p.finished(0, 500, 2000, 4);
        p.offered("a", Place.REAR, 600);
        assertFalse(p.due("a", 600));
        p.offered("a", Place.REAR, 630);
        assertTrue(p.due("a", 630));
    }
}
