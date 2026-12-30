/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.car.Attention;
import com.hadesvault.radar.core.car.Situation;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public class LookPlanTest {
    private static final Place F = Place.FRONT, B = Place.REAR, L = Place.LEFT, R = Place.RIGHT;
    private static final Place[] FOUR = {F, B, L, R};
    /** What the present player does without a break. */
    private static final int PLAYER_MS = 285;

    private long clock;

    /** Views with 20 pictures a second for a minute, as the engine asks the plan. */
    private final class Run {
        final Map<Place, Integer> looks = new EnumMap<>(Place.class);
        final Map<Place, Long> last = new EnumMap<>(Place.class);
        final Map<Place, Long> longest = new EnumMap<>(Place.class);
        int twice;
        long worked;
        int all;

        Run(LookPlan plan, int took, Place... views) {
            this(plan, took, 2, views);
        }

        Run(LookPlan plan, int took, int threads, Place... views) {
            Place before = null;
            long until = clock + 60_000;
            long now = clock;
            for (; now < until; now += 5) {
                if (now % 50 == 0) for (int i = 0; i < views.length; i++) plan.offered(id(views, i), views[i], now);
                if (plan.restMs(now) > 0) continue;
                for (int i = 0; i < views.length; i++) {
                    if (!plan.next(id(views, i), now)) continue;
                    Place p = views[i];
                    plan.began(id(views, i), now);
                    if (last.containsKey(p)) longest.merge(p, now - last.get(p), Math::max);
                    last.put(p, now);
                    looks.merge(p, 1, Integer::sum);
                    if (p == before) twice++;
                    before = p;
                    all++;
                    worked += (long) took * threads;
                    for (long end = now + took; now < end; now += 5) {
                        if (now % 50 == 0) for (int k = 0; k < views.length; k++) plan.offered(id(views, k), views[k], now);
                    }
                    plan.finished(now - took, now, (long) took * threads, threads);
                    now -= 5;
                    break;
                }
            }
            clock = now + 5 - now % 5;
        }

        private String id(Place[] views, int i) {
            return views[i].name() + i;
        }

        int of(Place p) {
            return looks.getOrDefault(p, 0);
        }

        int percent(Place p) {
            return Math.round(100f * looks.getOrDefault(p, 0) / all);
        }

        double seconds(Place p) {
            return 60.0 / looks.get(p);
        }

        /** The shares in the order front, rear, left, right. */
        void shares(int... wanted) {
            for (int i = 0; i < 4; i++) assertEquals(FOUR[i] + " of " + looks, wanted[i], percent(FOUR[i]), 2);
        }
    }

    private static LookPlan plan(Situation s) {
        LookPlan p = new LookPlan(8);
        p.situation(s, s == Situation.PARKED, false);
        return p;
    }

    @Test
    public void theOwnersOrder() {
        for (int took : new int[]{100, 200, PLAYER_MS, 430, 900}) {
            new Run(plan(Situation.REVERSING), took, FOUR).shares(10, 50, 22, 18);
            new Run(plan(Situation.NORMAL), took, FOUR).shares(42, 13, 25, 20);
            new Run(plan(Situation.HEAVY_TRAFFIC), took, FOUR).shares(18, 22, 32, 28);
            new Run(plan(Situation.PARKED), took, FOUR).shares(25, 25, 25, 25);
        }
    }

    @Test
    public void theFirstViewComesSoonAndTheFourthIsNotForgotten() {
        for (Situation s : Situation.values()) {
            Run r = new Run(plan(s), PLAYER_MS, FOUR);
            assertEquals(s + " twice in a row", 0, r.twice);
            for (Place p : FOUR) {
                assertTrue(s + " " + p + " " + r.longest, r.longest.get(p) <= 100_000.0 / s.share(p) * PLAYER_MS / 1000 + 3 * PLAYER_MS);
            }
        }
        assertTrue(new Run(plan(Situation.REVERSING), PLAYER_MS, FOUR).seconds(B) < 0.8);
        assertTrue(new Run(plan(Situation.NORMAL), PLAYER_MS, FOUR).seconds(F) < 0.8);
        assertTrue(new Run(plan(Situation.HEAVY_TRAFFIC), PLAYER_MS, FOUR).seconds(L) < 1.1);
    }

    @Test
    public void fewerViewsShareAllLooks() {
        assertEquals(100, new Run(plan(Situation.NORMAL), PLAYER_MS, B).percent(B));
        // Never twice in a row, so two views always take turns.
        assertEquals(50, new Run(plan(Situation.NORMAL), PLAYER_MS, F, B).percent(F), 1);
        Run three = new Run(plan(Situation.HEAVY_TRAFFIC), PLAYER_MS, F, L, R);
        assertTrue(three.looks.toString(), three.of(L) > three.of(R) && three.of(R) > 1.3 * three.of(F));
        // Two cameras at the same side get the looks of this side together.
        Run two = new Run(plan(Situation.NORMAL), PLAYER_MS, F, B, L, R, R);
        two.shares(42, 13, 25, 20);
    }

    @Test
    public void aViewInsideTheCarHasFewLooksButSome() {
        Run r = new Run(plan(Situation.NORMAL), PLAYER_MS, F, B, L, R, Place.INSIDE);
        assertTrue(r.looks.toString(), r.of(Place.INSIDE) >= 5 && r.of(Place.INSIDE) < r.of(B));
    }

    @Test
    public void somethingCloseMovesItsViewUpOnePlace() {
        LookPlan p = plan(Situation.HEAVY_TRAFFIC);
        offerAll(p, 0);
        p.found("REAR1", true);
        new Run(p, PLAYER_MS, FOUR).shares(18, 28, 32, 22);
        p.found("REAR1", false);
        new Run(p, PLAYER_MS, FOUR).shares(18, 22, 32, 28);
        // The way ahead is passed only by one of them, and comes before those with nothing close.
        LookPlan q = plan(Situation.NORMAL);
        offerAll(q, clock);
        for (int i = 1; i < 4; i++) q.found(FOUR[i].name() + i, true);
        new Run(q, PLAYER_MS, FOUR).shares(25, 13, 42, 20);
        // When all are close the order stays.
        for (int i = 0; i < 4; i++) p.found(FOUR[i].name() + i, true);
        new Run(p, PLAYER_MS, FOUR).shares(18, 22, 32, 28);
    }

    /** Its picture could not be read, and it must not be chosen again and again. */
    @Test
    public void aViewThatFailsGivesItsTurnToTheOthers() {
        LookPlan p = plan(Situation.REVERSING);
        int failed = 0;
        Map<Place, Integer> looks = new EnumMap<>(Place.class);
        for (long now = 0; now < 60_000; now += 5) {
            if (now % 50 == 0) for (Place x : FOUR) p.offered(x.name(), x, now);
            for (Place x : FOUR) {
                if (p.restMs(now) > 0 || !p.next(x.name(), now)) continue;
                if (x == B) {
                    p.failed(x.name(), now);
                    failed++;
                    continue;
                }
                p.began(x.name(), now);
                looks.merge(x, 1, Integer::sum);
                p.finished(now, now + PLAYER_MS, PLAYER_MS, 2);
                now += PLAYER_MS - PLAYER_MS % 5;
                if (now % 50 != 0) for (Place y : FOUR) p.offered(y.name(), y, now);
            }
        }
        assertTrue("tried again, but only now and then: " + failed, failed >= 20 && failed <= 60);
        assertEquals(3, looks.size());
        for (Place x : looks.keySet()) assertTrue(looks.toString(), looks.get(x) >= 30);
    }

    @Test
    public void nothingComesBeforeTheRearViewWhileReversing() {
        LookPlan p = plan(Situation.REVERSING);
        offerAll(p, 0);
        p.found("LEFT2", true);
        p.watched("LEFT2");
        p.attention(Attention.of(true, true));
        Run r = new Run(p, PLAYER_MS, FOUR);
        assertEquals(r.looks.toString(), 50, r.percent(B), 1);
        assertTrue(r.looks.toString(), r.of(F) >= 15);
    }

    @Test
    public void withTheTurnSignalBothSidesMoveUp() {
        LookPlan p = plan(Situation.NORMAL);
        p.attention(Attention.of(true, false));
        new Run(p, PLAYER_MS, FOUR).shares(20, 13, 33, 33);
        p.attention(Attention.NONE);
        new Run(p, PLAYER_MS, FOUR).shares(42, 13, 25, 20);
    }

    @Test
    public void movingOffInTrafficLooksAheadFirst() {
        LookPlan p = plan(Situation.HEAVY_TRAFFIC);
        offerAll(p, 0);
        for (int i = 0; i < 3; i++) look(p, 100 * i);
        p.situation(Situation.HEAVY_TRAFFIC, false, true);
        offerAll(p, 500);
        assertTrue("at once", p.next("FRONT0", 500));
        new Run(p, PLAYER_MS, FOUR).shares(32, 18, 28, 22);
    }

    @Test
    public void theRearViewIsNextWhenReversingBegins() {
        LookPlan p = plan(Situation.NORMAL);
        for (int i = 0; i < 9; i++) {
            offerAll(p, 300 * i);
            look(p, 300 * i);
        }
        offerAll(p, 2700);
        if (!p.next("REAR1", 2700)) {
            p.situation(Situation.REVERSING, false, false);
            assertTrue(p.next("REAR1", 2700));
        }
    }

    @Test
    public void theLargeViewIsLookedAtMoreOften() {
        LookPlan p = plan(Situation.NORMAL);
        p.watched("RIGHT3");
        new Run(p, PLAYER_MS, FOUR).shares(42, 13, 20, 25);
        p = plan(Situation.PARKED);
        p.watched("RIGHT3");
        Run r = new Run(p, PLAYER_MS, FOUR);
        assertTrue(r.looks.toString(), r.of(R) > 1.4 * r.of(L));
    }

    private static void offerAll(LookPlan p, long now) {
        for (int i = 0; i < 4; i++) p.offered(FOUR[i].name() + i, FOUR[i], now);
    }

    /** One look of 100 ms at the view that comes next. */
    private static String look(LookPlan p, long now) {
        for (int i = 0; i < 4; i++) {
            String id = FOUR[i].name() + i;
            if (!p.next(id, now)) continue;
            p.began(id, now);
            p.finished(now, now + 100, 100, 1);
            return id;
        }
        return null;
    }

    @Test
    public void aSilentViewHoldsUpNobody() {
        LookPlan p = plan(Situation.NORMAL);
        p.offered("dead", F, 0);
        Run r = new Run(p, PLAYER_MS, B, L, R);
        assertTrue(r.all + "", r.all > 200);
        // One that comes back has not saved up looks for all this time.
        r = new Run(p, PLAYER_MS, FOUR);
        assertEquals(0, r.twice);
        r.shares(42, 13, 25, 20);
    }

    @Test
    public void aChoiceStaysUntilItsLook() {
        LookPlan p = plan(Situation.NORMAL);
        for (long now = 0; now < 30_000; now += 300) {
            String chosen = null;
            for (long t = now; t < now + 300; t += 50) {
                offerAll(p, t);
                for (int i = 0; i < 4; i++) {
                    String id = FOUR[i].name() + i;
                    if (!p.next(id, t)) continue;
                    assertTrue(id + " after " + chosen, chosen == null || chosen.equals(id));
                    chosen = id;
                }
            }
            assertEquals(chosen, look(p, now + 299));
        }
        assertFalse("unknown", p.next("other", 30_000));
    }

    @Test
    public void whatHasNotChangedIsLeftOutForAWhile() {
        LookPlan p = plan(Situation.PARKED);
        Map<String, Integer> looks = new java.util.HashMap<>();
        long[] last = new long[4];
        for (long now = 0; now < 30_000; now += 250) {
            offerAll(p, now);
            // Only on the right side something goes on.
            for (int i = 0; i < 3; i++) p.still(FOUR[i].name() + i, now > 0);
            String id = look(p, now);
            if (id == null) continue;
            looks.merge(id, 1, Integer::sum);
            for (int i = 0; i < 4; i++) if (id.startsWith(FOUR[i].name())) last[i] = now;
            for (int i = 0; i < 4; i++) assertTrue(FOUR[i] + " at " + now, now - last[i] <= LookPlan.STILL_MS + 1000);
        }
        assertTrue(looks.toString(), looks.get("RIGHT3") > 3 * looks.get("FRONT0"));
        assertTrue(looks.toString(), looks.get("FRONT0") >= 10);
        assertTrue("called too slow only later", p.usefulMs("FRONT0") > LookPlan.USEFUL_MS);
        // Moving or reversing, every view gets its turn.
        for (Situation s : new Situation[]{Situation.REVERSING, Situation.NORMAL}) {
            p = plan(s);
            p.situation(s, s == Situation.REVERSING, false);
            int n = 0;
            for (long now = 0; now < 30_000; now += 250) {
                offerAll(p, now);
                for (int i = 0; i < 4; i++) p.still(FOUR[i].name() + i, true);
                if (look(p, now) != null) n++;
            }
            assertEquals(120, n);
        }
    }

    @Test
    public void everythingStillMeansFewLooks() {
        LookPlan p = plan(Situation.PARKED);
        int n = 0;
        for (long now = 0; now < 30_000; now += 250) {
            offerAll(p, now);
            for (int i = 0; i < 4; i++) p.still(FOUR[i].name() + i, true);
            if (look(p, now) != null) n++;
        }
        assertTrue(n + "", n >= 44 && n <= 60);
        // A change ends it at once.
        offerAll(p, 30_000);
        for (int i = 0; i < 4; i++) if (p.next(FOUR[i].name() + i, 30_000)) p.began(FOUR[i].name() + i, 30_000);
        offerAll(p, 30_100);
        p.still("LEFT2", false);
        // At the most one other view was due already.
        String first = look(p, 30_100);
        assertTrue("LEFT2".equals(first) || "LEFT2".equals(look(p, 30_300)));
    }

    /** The whole app, and not only the detector, stays below two of the eight cores. */
    @Test
    public void theLimitOfTheProcessor() {
        for (int took : new int[]{100, 200, 285, 600}) {
            for (int threads : new int[]{1, 2, 3, 4}) {
                Run r = new Run(plan(Situation.NORMAL), took, threads, FOUR);
                String at = took + " ms, " + threads + " threads: " + r.all;
                assertTrue(at, r.worked <= 0.255 * 8 * 60_000);
                assertTrue(at + " not less than it may", r.all >= Math.min(60_000 / took, 0.24 * 8 * 60_000 / took / threads));
            }
        }
    }

    @Test
    public void restsLongerWhenItWorksMore() {
        LookPlan p = plan(Situation.REVERSING);
        p.offered("a", B, 0);
        p.began("a", 0);
        // 2 seconds of work on 8 cores with a share of a quarter: one second, and half of it has passed.
        p.finished(0, 500, 2000, 4);
        assertEquals(500, p.restMs(500));
        assertEquals(1, p.restMs(999));
        assertEquals(0, p.restMs(1000));
        // What was not used up gives no right to more later.
        p.began("a", 9000);
        p.finished(9000, 9500, 2000, 4);
        assertEquals("in 9 seconds only 2 were worked", 0, p.restMs(9500));
    }

    /** Other apps need the player now: the runs take longer, and Radar steps back. */
    @Test
    public void slowerRunsMeanMoreRest() {
        LookPlan p = plan(Situation.NORMAL);
        long now = 0;
        for (int i = 0; i < 50; i++) now = one(p, now, 200);
        assertEquals("goes on at once", 0, p.restMs(now));
        for (int i = 0; i < 10; i++) now = one(p, now, 240);
        assertEquals("a little is normal", 0, p.restMs(now));
        for (int i = 0; i < 10; i++) now = one(p, now, 500);
        assertTrue(p.restMs(now) + "", p.restMs(now) >= 100 && p.restMs(now) <= 250);
        for (int i = 0; i < 40; i++) now = one(p, now, 200);
        assertEquals(0, p.restMs(now));
    }

    private static long one(LookPlan p, long now, long took) {
        now += p.restMs(now);
        p.offered("a", F, now);
        p.began("a", now);
        p.finished(now, now + took, took, 1);
        return now + took;
    }

    @Test
    public void usefulTimesFollowTheShares() {
        LookPlan p = plan(Situation.NORMAL);
        new Run(p, PLAYER_MS, FOUR);
        assertEquals(LookPlan.USEFUL_MS, p.usefulMs("FRONT0"));
        assertTrue("the fourth view waits longer by plan", p.usefulMs("REAR1") > 3500);
        assertEquals("the view that matters most has no room", LookPlan.USEFUL_MS, p.lateMs("FRONT0"));
        assertEquals(LookPlan.USEFUL_MS, p.usefulMs("LEFT2"));
        assertEquals("one look more", LookPlan.USEFUL_MS + 500, p.lateMs("LEFT2"));
        assertTrue(p.lateMs("REAR1") > p.usefulMs("REAR1") && p.lateMs("REAR1") < 5000);
        assertEquals(PLAYER_MS / 0.42, p.gapMs("FRONT0"), 60);
        assertEquals(PLAYER_MS / 0.13, p.gapMs("REAR1"), 200);
        assertEquals(0, p.gapMs("other"));
        p.remove("REAR1");
        assertEquals(0, p.gapMs("REAR1"));
    }

    private static String seldom(LookPlan plan) {
        List<String> out = new ArrayList<>();
        for (String id : new String[]{"FRONT0", "REAR1", "LEFT2", "RIGHT3"}) if (plan.seldom(id)) out.add(id);
        return out.toString();
    }

    /** On a slow player the others are not watched at all, instead of all of them much too seldom. */
    @Test
    public void aSlowPlayerLooksOnlyAtWhatMattersMost() {
        LookPlan plan = new LookPlan(8);
        plan.regular(2);
        Run r = new Run(plan, 900, FOUR);
        assertTrue(r.of(F) > 20 && r.of(L) > 15);
        assertEquals(0, r.of(B) + r.of(R));
        assertEquals("[REAR1, RIGHT3]", seldom(plan));
        plan.situation(Situation.REVERSING, false, false);
        r = new Run(plan, 900, FOUR);
        assertTrue(r.of(B) > 20);
        assertFalse(plan.seldom("REAR1"));
        plan.regular(1);
        r = new Run(plan, 900, FOUR);
        assertEquals(r.all, r.of(B));
        assertEquals("[FRONT0, LEFT2, RIGHT3]", seldom(plan));
        plan.regular(LookPlan.ALL);
        assertEquals("[]", seldom(plan));
        r = new Run(plan, 285, FOUR);
        for (Place p : FOUR) assertTrue(r.of(p) > 0);
    }
}
