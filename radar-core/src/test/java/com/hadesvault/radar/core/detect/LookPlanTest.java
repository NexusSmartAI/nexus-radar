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
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public class LookPlanTest {
    private static final Place F = Place.FRONT, B = Place.REAR, L = Place.LEFT, R = Place.RIGHT;
    private static final Place[] FOUR = {F, B, L, R};
    /** What the present player does without a break. */
    private static final int PLAYER_MS = 285;

    private long clock;
    /** Each look at this side finds something close. */
    private Place close;

    /** Views with 20 pictures a second for a minute, as the engine asks the plan. */
    private final class Run {
        final Map<Place, Integer> looks = new EnumMap<>(Place.class);
        final Map<Place, Long> last = new EnumMap<>(Place.class);
        final Map<Place, Long> longest = new EnumMap<>(Place.class);
        int twice;
        long worked;
        int all;

        Run(LookPlan plan, int took, Place... views) {
            this(plan, took, 2, 20, views);
        }

        /** The runs of a player are never equally long; with equal ones the views would only go round and round. */
        Run(LookPlan plan, int usual, int threads, int percent, Place... views) {
            Random spread = new Random(5);
            Place before = null;
            long until = clock + 60_000;
            long now = clock;
            for (; now < until; now += 5) {
                if (now % 50 == 0) for (int i = 0; i < views.length; i++) plan.offered(id(views, i), views[i], now);
                if (plan.restMs(now) > 0) continue;
                for (int i = 0; i < views.length; i++) {
                    if (!plan.next(id(views, i), now)) continue;
                    Place p = views[i];
                    int took = usual * (100 - percent + spread.nextInt(2 * percent + 1)) / 100;
                    plan.began(id(views, i), now - now % 50, now);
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
                    plan.found(id(views, i), p == close, now);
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

        /** The shares in the order front, rear, left, right, as far as whole looks can keep them. */
        void shares(int... wanted) {
            for (int i = 0; i < 4; i++) assertEquals(FOUR[i] + " of " + looks, wanted[i], percent(FOUR[i]), 3);
        }
    }

    private static LookPlan plan(Situation s) {
        LookPlan p = new LookPlan(8);
        p.situation(s, s == Situation.PARKED, false);
        return p;
    }

    /** With whole looks the main view gets a bit less than its share, and what is left goes to the others alike. */
    @Test
    public void theOwnersOrder() {
        for (int took : new int[]{100, 200, PLAYER_MS, 430, 900}) {
            new Run(plan(Situation.REVERSING), took, FOUR).shares(11, 49, 20, 20);
            new Run(plan(Situation.FAST), took, FOUR).shares(44, 18, 20, 18);
            new Run(plan(Situation.ALL_ROUND), took, FOUR).shares(26, 24, 26, 24);
            new Run(plan(Situation.PARKED), took, FOUR).shares(25, 25, 25, 25);
        }
    }

    /** The longest time without a look, for each view: what comes from behind is beside the car after 3 seconds. */
    @Test
    public void noViewWaitsLong() {
        for (int took : new int[]{200, PLAYER_MS, 450}) {
            Run r = new Run(plan(Situation.FAST), took, FOUR);
            String at = took + " ms: " + r.longest;
            assertTrue(at, r.longest.get(F) <= 3 * took + 50);
            for (Place p : new Place[]{B, L, R}) assertTrue(at, r.longest.get(p) <= 8 * took + 50);
            r = new Run(plan(Situation.ALL_ROUND), took, FOUR);
            for (Place p : FOUR) assertTrue(took + " ms: " + r.longest, r.longest.get(p) <= 5 * took + 50);
            r = new Run(plan(Situation.REVERSING), took, FOUR);
            assertTrue(took + " ms: " + r.longest, r.longest.get(B) <= 2.4 * took + 50 && r.longest.get(F) <= 12 * took + 50);
        }
        assertTrue(new Run(plan(Situation.FAST), PLAYER_MS, FOUR).longest.get(B) <= 2600);
    }

    /** The front may come again and again, but others at the most twice in a row on a road, and once while reversing. */
    @Test
    public void theMainViewNeverWaitsLongForTheOthers() {
        for (Situation s : new Situation[]{Situation.FAST, Situation.REVERSING}) {
            LookPlan p = plan(s);
            int row = 0;
            for (long now = 0; now < 60_000; now += 300) {
                offerAll(p, now);
                for (int i = 0; i < 4; i++) p.expected(FOUR[i].name() + i, true);
                row = look(p, now).startsWith(s.main().name()) ? 0 : row + 1;
                assertTrue(s + " " + row, row <= s.others());
            }
        }
    }

    @Test
    public void fewerViewsShareAllLooks() {
        assertEquals(100, new Run(plan(Situation.FAST), PLAYER_MS, B).percent(B));
        assertEquals(70, new Run(plan(Situation.FAST), PLAYER_MS, F, B).percent(F), 5);
        Run three = new Run(plan(Situation.ALL_ROUND), PLAYER_MS, F, L, R);
        for (Place p : new Place[]{F, L, R}) assertEquals(33, three.percent(p), 3);
        // Two cameras at the same side get the looks of this side together.
        Run two = new Run(plan(Situation.FAST), PLAYER_MS, F, B, L, R, R);
        assertTrue(two.looks.toString(), two.of(F) > 2 * two.of(R) && two.of(R) < 1.4 * two.of(L));
    }

    @Test
    public void aViewInsideTheCarHasFewLooksButSome() {
        Run r = new Run(plan(Situation.FAST), PLAYER_MS, F, B, L, R, Place.INSIDE);
        assertTrue(r.looks.toString(), r.of(Place.INSIDE) >= 5 && r.of(Place.INSIDE) < r.of(B));
    }

    @Test
    public void somethingCloseMakesItsViewMoreImportantForAWhile() {
        LookPlan p = plan(Situation.ALL_ROUND);
        close = B;
        Run r = new Run(p, PLAYER_MS, FOUR);
        for (Place other : new Place[]{F, L, R}) {
            assertTrue(r.looks.toString(), r.of(B) > 1.05 * r.of(other) && r.of(other) >= 45);
        }
        close = null;
        clock += 5000;
        p.found("REAR1", true, clock);
        // One look without it is not the end, as the detector misses a thing now and then; but it does not count for ever.
        p.found("REAR1", false, clock + 50);
        double soon = near(p, clock + 100);
        assertTrue(near(p, clock + 2000) > 1.2 * soon);
    }

    /** The time between two looks at the rear, as the plan sees it now. */
    private static double near(LookPlan p, long now) {
        offerAll(p, now);
        look(p, now);
        offerAll(p, now + 1);
        for (int i = 0; i < 4; i++) p.next(FOUR[i].name() + i, now + 1);
        return p.gapMs("REAR1");
    }

    /** What another camera has seen and what should be here by now gets a look that confirms it. */
    @Test
    public void whatIsExpectedGetsALookSoon() {
        for (Situation s : new Situation[]{Situation.FAST, Situation.ALL_ROUND}) {
            int before = 0;
            for (boolean expected : new boolean[]{false, true}) {
                LookPlan p = plan(s);
                long last = 0;
                int longest = 0;
                for (long now = 0; now < 60_000; now += 300) {
                    offerAll(p, now);
                    p.expected("RIGHT3", expected);
                    if (!"RIGHT3".equals(look(p, now))) continue;
                    if (now > 3000) longest = Math.max(longest, (int) (now - last));
                    last = now;
                }
                if (expected) assertTrue(s + " " + longest + " instead of " + before, longest <= 900 && longest < before);
                before = longest;
            }
        }
    }

    /** In a jam something is expected nearly always, on both sides. */
    @Test
    public void whatIsExpectedKeepsNoOtherViewWaiting() {
        for (Situation s : new Situation[]{Situation.FAST, Situation.ALL_ROUND}) {
            for (Place[] some : new Place[][]{{L}, {L, R}, {R, B}}) {
                LookPlan p = plan(s);
                Map<Place, Long> last = new EnumMap<>(Place.class);
                for (long now = 0; now < 60_000; now += 430) {
                    offerAll(p, now);
                    for (int i = 0; i < 4; i++) for (Place e : some) if (FOUR[i] == e) p.expected(e.name() + i, true);
                    String id = look(p, now);
                    for (int i = 0; i < 4; i++) if ((FOUR[i].name() + i).equals(id)) last.put(FOUR[i], now);
                    for (Place o : FOUR) {
                        long waited = now - last.getOrDefault(o, 0L);
                        assertTrue(s + " " + Arrays.toString(some) + " " + o + " waits " + waited, waited <= 4000);
                    }
                }
            }
        }
    }

    /** The side with traffic comes more often, stays for a while, and both are alike again when nothing comes any more. */
    @Test
    public void theSideWithTrafficWhileReversing() {
        LookPlan p = plan(Situation.REVERSING);
        p.side(L, 0);
        new Run(p, PLAYER_MS, FOUR).shares(11, 50, 26, 13);
        p.side(L, 100_000);
        p.side(R, 101_000);
        assertTrue("too soon", new Run(p, PLAYER_MS, FOUR).of(L) > 40);
        p.side(R, 102_001);
        new Run(p, PLAYER_MS, FOUR).shares(11, 50, 13, 26);
        p.side(null, 105_000);
        assertTrue("one look can miss it", new Run(p, PLAYER_MS, FOUR).of(L) < 40);
        p.side(null, 105_002);
        new Run(p, PLAYER_MS, FOUR).shares(11, 49, 20, 20);
    }

    /** The recorder gives several pictures at once. While the front has no new one, the others use the time. */
    @Test
    public void nobodyWaitsForAViewWithoutANewPicture() {
        LookPlan p = plan(Situation.FAST);
        offerAll(p, 0);
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (long now = 0; now < 800; now += 200) {
            for (int i = 0; i < 4; i++) {
                String id = FOUR[i].name() + i;
                if (!p.next(id, now)) continue;
                p.began(id, 0, now);
                p.finished(now, now + 100, 100, 1);
                seen.add(id);
                break;
            }
            // Each view goes on to say that it is there, with the same picture.
        }
        assertEquals(4, seen.size());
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
                p.began(x.name(), now - now % 50, now);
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
        p.found("LEFT2", true, 0);
        p.expected("LEFT2", true);
        p.watched("LEFT2");
        p.attention(Attention.of(true, true));
        Run r = new Run(p, PLAYER_MS, FOUR);
        assertEquals(r.looks.toString(), 50, r.percent(B), 2);
        assertTrue(r.looks.toString(), r.of(F) >= 12);
    }

    @Test
    public void withTheTurnSignalBothSidesCountForMore() {
        LookPlan p = plan(Situation.FAST);
        p.attention(Attention.of(true, false));
        Run r = new Run(p, PLAYER_MS, FOUR);
        assertTrue(r.looks.toString(), r.of(L) > 1.1 * r.of(B) && r.of(R) > 1.1 * r.of(B));
        assertTrue("the front stays first", r.of(F) > 1.3 * r.of(L));
        p.attention(Attention.NONE);
        new Run(p, PLAYER_MS, FOUR).shares(44, 18, 20, 18);
    }

    @Test
    public void movingOffInTrafficLooksAheadFirst() {
        LookPlan p = plan(Situation.ALL_ROUND);
        offerAll(p, 0);
        for (int i = 0; i < 3; i++) look(p, 100 * i);
        p.situation(Situation.ALL_ROUND, false, true);
        offerAll(p, 500);
        assertTrue("at once", p.next("FRONT0", 500));
        Run r = new Run(p, PLAYER_MS, FOUR);
        for (Place x : new Place[]{B, L, R}) assertTrue(r.looks.toString(), r.of(F) > 1.2 * r.of(x));
    }

    @Test
    public void theRearViewIsNextWhenReversingBegins() {
        LookPlan p = plan(Situation.FAST);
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
        LookPlan p = plan(Situation.FAST);
        p.watched("RIGHT3");
        Run r = new Run(p, PLAYER_MS, FOUR);
        assertTrue(r.looks.toString(), r.of(R) > r.of(L) && r.of(F) > r.of(R));
        p = plan(Situation.PARKED);
        p.watched("RIGHT3");
        r = new Run(p, PLAYER_MS, FOUR);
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
            p.began(id, now, now);
            p.finished(now, now + 100, 100, 1);
            return id;
        }
        return null;
    }

    @Test
    public void aSilentViewHoldsUpNobody() {
        LookPlan p = plan(Situation.FAST);
        p.offered("dead", F, 0);
        Run r = new Run(p, PLAYER_MS, B, L, R);
        assertTrue(r.all + "", r.all > 200);
        // One that comes back has not saved up looks for all this time.
        r = new Run(p, PLAYER_MS, FOUR);
        r.shares(44, 18, 20, 18);
    }

    @Test
    public void aChoiceStaysUntilItsLook() {
        LookPlan p = plan(Situation.FAST);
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
        for (Situation s : new Situation[]{Situation.REVERSING, Situation.FAST}) {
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
        for (int i = 0; i < 4; i++) if (p.next(FOUR[i].name() + i, 30_000)) p.began(FOUR[i].name() + i, 30_000, 30_000);
        offerAll(p, 30_100);
        p.still("LEFT2", false);
        p.moved("LEFT2", 30_100);
        // At the most one other view was due already.
        String first = look(p, 30_100);
        assertTrue("LEFT2".equals(first) || "LEFT2".equals(look(p, 30_300)));
    }

    /** The whole app, and not only the detector, stays below two of the eight cores. */
    @Test
    public void theLimitOfTheProcessor() {
        for (int took : new int[]{100, 200, 285, 600}) {
            for (int threads : new int[]{1, 2, 3, 4}) {
                Run r = new Run(plan(Situation.FAST), took, threads, 0, FOUR);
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
        p.began("a", 0, 0);
        // 2 seconds of work on 8 cores with a share of a quarter: one second, and half of it has passed.
        p.finished(0, 500, 2000, 4);
        assertEquals(500, p.restMs(500));
        assertEquals(1, p.restMs(999));
        assertEquals(0, p.restMs(1000));
        // What was not used up gives no right to more later.
        p.began("a", 0, 9000);
        p.finished(9000, 9500, 2000, 4);
        assertEquals("in 9 seconds only 2 were worked", 0, p.restMs(9500));
    }

    /** Other apps need the player now: the runs take longer, and Radar steps back. */
    @Test
    public void slowerRunsMeanMoreRest() {
        LookPlan p = plan(Situation.FAST);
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
        p.began("a", now, now);
        p.finished(now, now + took, took, 1);
        return now + took;
    }

    @Test
    public void usefulTimesFollowTheShares() {
        LookPlan p = plan(Situation.FAST);
        new Run(p, PLAYER_MS, FOUR);
        assertEquals(LookPlan.USEFUL_MS, p.usefulMs("FRONT0"));
        assertTrue("the fourth view waits longer by plan", p.usefulMs("REAR1") > 2800);
        assertEquals("the view that matters most has no room", LookPlan.USEFUL_MS, p.lateMs("FRONT0"));
        assertEquals("one look more", p.usefulMs("LEFT2") + 500, p.lateMs("LEFT2"));
        assertTrue(p.lateMs("REAR1") > p.usefulMs("REAR1") && p.lateMs("REAR1") < 5000);
        assertEquals(PLAYER_MS / 0.48, p.gapMs("FRONT0"), 60);
        assertEquals(PLAYER_MS / 0.17, p.gapMs("REAR1"), 200);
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
        LookPlan plan = plan(Situation.FAST);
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

    /** In some views something is close and expected all the time. @return the longest gap of any view in ms */
    private long longestGap(Situation s, int took, Place... busy) {
        LookPlan plan = plan(s);
        long longest = 0;
        for (int minute = 0; minute < 5; minute++) {
            Map<Place, Long> last = new EnumMap<>(Place.class);
            for (long until = clock + 60_000; clock < until; clock += 10) {
                for (int i = 0; i < 4; i++) plan.offered("v" + i, FOUR[i], clock);
                for (Place p : busy) {
                    plan.expected("v" + p2(p), true);
                    plan.found("v" + p2(p), true, clock);
                }
                if (plan.restMs(clock) > 0) continue;
                for (int i = 0; i < 4; i++) {
                    if (!plan.next("v" + i, clock)) continue;
                    plan.began("v" + i, clock, clock);
                    if (last.containsKey(FOUR[i])) longest = Math.max(longest, clock - last.get(FOUR[i]));
                    last.put(FOUR[i], clock);
                    clock += took;
                    plan.finished(clock - took, clock, took, 1);
                    break;
                }
            }
        }
        return longest;
    }

    private static int p2(Place p) {
        return Arrays.asList(FOUR).indexOf(p);
    }

    @Test
    public void noViewWaitsMuchLongerThanFourSeconds() {
        for (Situation s : new Situation[]{Situation.ALL_ROUND, Situation.FAST}) {
            for (Place other : new Place[]{B, L, R}) {
                long slow = longestGap(s, 435, F, other), usual = longestGap(s, 285, F, other);
                assertTrue(s + " " + other + " slow " + slow, slow <= 4900);
                assertTrue(s + " " + other + " usual " + usual, usual <= 4300);
            }
        }
    }
}
