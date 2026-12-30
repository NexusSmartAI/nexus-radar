/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** The plan against a made-up player whose camera service has limits. */
public class CameraPlanTest {
    /** How the player refuses one camera too many. */
    private enum Refusal { LIMIT, FAILED, NO_PICTURES, PUSHES_OUT }

    private final Map<String, SourceState> told = new HashMap<>();
    /** Open cameras of Radar and the time when their next event is due. */
    private final Map<String, Long> open = new LinkedHashMap<>();
    private final Set<String> pictures = new HashSet<>();
    private final Set<String> silent = new HashSet<>();
    private final Set<String> dead = new HashSet<>();
    private final Set<String> otherApp = new HashSet<>();
    private final Map<String, Long> closing = new HashMap<>();
    private final Map<String, Integer> opened = new HashMap<>();
    private final Map<String, Long> openMs = new HashMap<>();
    private long openingMs = 300;
    private int fits = 8;
    private Refusal refusal = Refusal.LIMIT;
    private int most;
    private long now;
    /** What the player says about the car. */
    private Reversing car = Reversing.UNKNOWN;

    private final CameraPlan plan = new CameraPlan(new CameraPlan.Act() {
        @Override
        public void open(String id) {
            assertFalse("opened twice", open.containsKey(id));
            assertFalse("another app has it: " + id, otherApp.contains(id));
            open.put(id, now + openingMs);
            opened.merge(id, 1, Integer::sum);
            most = Math.max(most, open.size());
        }

        @Override
        public void close(String id) {
            open.remove(id);
            pictures.remove(id);
            closing.put(id, now + 100);
        }

        @Override
        public void tell(String id, SourceState state) {
            told.put(id, state);
        }
    });

    private void start(String... ids) {
        plan.watching(now);
        Place[] places = {Place.REAR, Place.FRONT, Place.LEFT, Place.RIGHT};
        for (int i = 0; i < ids.length; i++) plan.add(ids[i], places[i], now);
        plan.step(now);
    }

    private void end(String id, SourceState why) {
        open.remove(id);
        pictures.remove(id);
        plan.failed(id, why, true, now);
        plan.free(id, now);
    }

    private void run(long ms) {
        for (long until = now + ms; now < until; now += 50) {
            for (String id : new HashSet<>(closing.keySet())) {
                if (closing.get(id) > now) continue;
                closing.remove(id);
                plan.closed(id, now);
                if (!open.containsKey(id) && !otherApp.contains(id)) plan.free(id, now);
            }
            for (String id : new LinkedHashSet<>(open.keySet())) {
                if (!open.containsKey(id) || open.get(id) > now || pictures.contains(id)) continue;
                if (dead.contains(id)) {
                    end(id, SourceState.FAILED);
                    continue;
                }
                if (open.size() > fits) {
                    if (refusal == Refusal.LIMIT || refusal == Refusal.FAILED) {
                        end(id, refusal == Refusal.LIMIT ? SourceState.LIMIT : SourceState.FAILED);
                        continue;
                    }
                    if (refusal == Refusal.PUSHES_OUT) end(open.keySet().iterator().next(), SourceState.LOST);
                }
                plan.busy(id, now);
                if (!open.containsKey(id)) continue; // The news made the plan close it.
                plan.running(id, now);
                if (silent.contains(id) || open.size() > fits) continue;
                pictures.add(id);
                plan.picture(id, now);
            }
            for (String id : pictures) openMs.merge(id, 50L, Long::sum);
            plan.reversing(car, now);
            plan.step(now);
        }
    }

    /** What the factory reversing view does. */
    private void otherAppTakes(String id) {
        otherApp.add(id);
        if (open.containsKey(id)) {
            open.remove(id);
            pictures.remove(id);
            plan.failed(id, SourceState.LOST, true, now);
        }
        plan.busy(id, now);
    }

    private void otherAppGives(String id) {
        otherApp.remove(id);
        plan.free(id, now);
    }

    private void assertTurns(int atOnce, String... ids) {
        openMs.clear();
        opened.clear();
        most = 0;
        run(120_000);
        assertEquals(atOnce, most);
        assertEquals(atOnce, plan.limit());
        long expected = 120_000L * atOnce / ids.length;
        for (String id : ids) {
            assertTrue(id + " open for " + openMs.get(id), openMs.getOrDefault(id, 0L) > expected * 0.7);
            assertTrue(told.get(id) + "", told.get(id) == SourceState.RUNNING || told.get(id) == SourceState.RESTING
                    || told.get(id) == SourceState.OPENING);
        }
    }

    @Test
    public void opensAllOneAfterTheOther() {
        start("a", "b", "c", "d");
        assertEquals(1, open.size());
        run(3_000);
        assertEquals(4, pictures.size());
        run(60_000);
        for (String id : open.keySet()) {
            assertEquals(1, (int) opened.get(id));
            assertEquals(SourceState.RUNNING, told.get(id));
        }
    }

    @Test
    public void measuresTheLimitAndTakesTurns() {
        for (int n = 1; n <= 3; n++) {
            CameraPlanTest t = new CameraPlanTest();
            t.fits = n;
            t.start("a", "b", "c", "d");
            t.run(20_000);
            t.assertTurns(n, "a", "b", "c", "d");
        }
    }

    @Test
    public void otherSignsOfALimit() {
        for (Refusal r : new Refusal[]{Refusal.FAILED, Refusal.NO_PICTURES, Refusal.PUSHES_OUT}) {
            CameraPlanTest t = new CameraPlanTest();
            t.fits = 2;
            t.refusal = r;
            t.start("a", "b", "c", "d");
            t.run(30_000);
            t.assertTurns(2, "a", "b", "c", "d");
        }
    }

    @Test
    public void aBrokenCameraIsNoLimit() {
        for (boolean noPictures : new boolean[]{true, false}) {
            CameraPlanTest t = new CameraPlanTest();
            (noPictures ? t.silent : t.dead).add("b");
            t.start("a", "b", "c", "d");
            t.run(60_000);
            assertEquals(SourceState.FAILED, t.told.get("b"));
            assertEquals(3, t.pictures.size());
            int before = t.opened.get("b");
            t.run(60_000);
            assertEquals("only a tap tries again", before, (int) t.opened.get("b"));
            assertEquals(3, t.pictures.size());
        }
    }

    @Test
    public void aSingleCameraWithoutPicturesStaysOpen() {
        silent.add("a");
        start("a");
        run(20_000);
        assertEquals(SourceState.RUNNING, told.get("a"));
        assertEquals(1, (int) opened.get("a"));
    }

    @Test
    public void aTakenCameraComesBackOnlyAfterATap() {
        start("a", "b");
        run(10_000);
        otherAppTakes("a");
        run(5_000);
        otherAppGives("a");
        run(60_000);
        assertEquals(SourceState.LOST, told.get("a"));
        assertEquals(1, (int) opened.get("a"));
        assertEquals("the other one was given up", SourceState.PAUSED, told.get("b"));
        assertEquals(1, (int) opened.get("b"));
        plan.retry("a", now);
        run(5_000);
        assertEquals(SourceState.RUNNING, told.get("a"));
        assertEquals(SourceState.RUNNING, told.get("b"));
    }

    @Test
    public void nothingNewOpensAfterALoss() {
        fits = 1;
        start("a", "b", "c");
        run(30_000);
        String mine = pictures.iterator().next();
        opened.clear();
        otherAppTakes(mine);
        run(5_000);
        otherAppGives(mine);
        run(60_000);
        assertTrue(opened.isEmpty());
        for (String id : new String[]{"a", "b", "c"}) {
            assertEquals(id.equals(mine) ? SourceState.LOST : SourceState.PAUSED, told.get(id));
        }
        plan.retry(mine, now);
        run(1_000);
        assertEquals("the tapped one first", SourceState.RUNNING, told.get(mine));
        assertTurns(1, "a", "b", "c");
    }

    @Test
    public void aLossErrorIsRememberedUntilATap() {
        start("a", "b");
        run(5_000);
        otherAppTakes("a");
        otherAppGives("a");
        plan.remove("a", now);
        plan.add("a", Place.REAR, now);
        assertEquals(SourceState.LOST, told.get("a"));
        run(10_000);
        assertFalse(open.containsKey("a"));
        plan.forgetErrors();
        plan.remove("a", now);
        plan.add("a", Place.REAR, now);
        run(3_000);
        assertTrue(pictures.contains("a"));
    }

    @Test
    public void turnsPauseWhileAnotherAppUsesACamera() {
        fits = 1;
        start("a", "b");
        run(20_000);
        otherAppTakes("x");
        run(200);
        opened.clear();
        run(30_000);
        assertTrue(opened.isEmpty());
        otherAppGives("x");
        run(30_000);
        assertTrue("only a tap opens them again", opened.isEmpty());
        plan.retry("a", now);
        assertTurns(1, "a", "b");
    }

    /** The factory 360 app takes one camera after the other and must find all of them free. */
    @Test
    public void allCamerasAreGivenUpAtOnce() {
        for (String taken : new String[]{"a", "x"}) {
            CameraPlanTest t = new CameraPlanTest();
            t.start("a", "b", "c");
            t.run(10_000);
            assertEquals(3, t.pictures.size());
            t.otherAppTakes(taken);
            assertTrue("in the same moment", t.open.isEmpty());
            assertTrue(t.plan.otherApp(t.now));
            t.opened.clear();
            t.run(60_000);
            assertTrue(t.opened.isEmpty());
            assertEquals(SourceState.PAUSED, t.told.get("b"));
            assertEquals(SourceState.PAUSED, t.told.get("c"));
        }
    }

    /** Android's news that our own camera is free comes late; that is no other app. */
    @Test
    public void aSlowReleaseIsNotTakenForAnotherApp() {
        plan.watching(0);
        plan.add("a", Place.REAR, 0);
        plan.add("b", Place.FRONT, 0);
        plan.cap(1);
        plan.step(0);
        plan.running("a", 10);
        plan.busy("a", 10);
        plan.picture("a", 20);
        long closed = 20 + CameraPlan.TURN_MS;
        plan.step(closed);
        plan.closed("a", closed);
        plan.step(closed + CameraPlan.SETTLE_MS + 500);
        assertFalse(plan.otherApp(closed + CameraPlan.SETTLE_MS + 500));
        assertTrue(open.containsKey("b"));
        assertTrue("but not for ever", plan.otherApp(closed + CameraPlan.OWN_CLOSE_MS));
    }

    /** One of four cameras never gives pictures, so it must not lower the limit of the others for good. */
    @Test
    public void aSilentCameraDoesNotLowerARealLimit() {
        for (Refusal r : new Refusal[]{Refusal.LIMIT, Refusal.FAILED, Refusal.NO_PICTURES}) {
            for (String bad : new String[]{"a", "b", "c", "d"}) {
                CameraPlanTest t = new CameraPlanTest();
                t.fits = 2;
                t.refusal = r;
                t.silent.add(bad);
                t.start("a", "b", "c", "d");
                t.run(120_000);
                assertEquals(r + " " + bad, SourceState.FAILED, t.told.get(bad));
                assertEquals(r + " " + bad, 2, t.plan.limit());
                assertEquals(2, t.open.size());
            }
        }
    }

    /** The reversing view comes while Radar is still opening its cameras; there is no limit known yet. */
    @Test
    public void openingStopsWhenAnotherAppComes() {
        openingMs = 900;
        start("a", "b", "c", "d");
        run(1_050);
        otherAppTakes("x");
        assertTrue(plan.otherApp(now));
        Map<String, Integer> before = new HashMap<>(opened);
        assertTrue(before.size() + " open", before.size() < 4);
        run(30_000);
        assertEquals(before, opened);
        assertEquals(SourceState.PAUSED, told.get("d"));
        otherAppGives("x");
        run(5_000);
        assertEquals("only a tap goes on", before, opened);
        plan.retry("a", now);
        assertFalse(plan.otherApp(now));
        run(8_000);
        assertEquals(4, pictures.size());
    }

    @Test
    public void startedWithTheCarInReverseGear() {
        plan.forgetErrors();
        plan.startsAlone();
        otherApp.add("x");
        start("a", "b");
        plan.busy("x", now);
        run(20_000);
        assertTrue(opened.isEmpty());
        assertEquals(SourceState.PAUSED, told.get("a"));
        otherAppGives("x");
        run(5_000);
        assertEquals("nothing was taken from us, so no tap is needed", 2, pictures.size());
    }

    @Test
    public void startedWithTheCarHearsFirstWhoUsesACamera() {
        plan.startsAlone();
        start("a", "b");
        assertTrue(opened.isEmpty());
        assertEquals(SourceState.OPENING, told.get("a"));
        run(5_000);
        assertEquals(2, pictures.size());
    }

    @Test
    public void aTapOpensBesideAnotherApp() {
        plan.startsAlone();
        otherApp.add("x");
        start("a", "b");
        plan.busy("x", now);
        run(5_000);
        assertTrue(opened.isEmpty());
        plan.retry("a", now);
        run(5_000);
        assertEquals(2, pictures.size());
        assertFalse(plan.otherApp(now));
    }

    /** A player whose 360 app holds one camera all the time, and that tells whether the car drives backwards. */
    @Test
    public void startedWithTheCarBesideAnAppThatAlwaysHasACamera() {
        car = Reversing.NO;
        plan.startsAlone();
        otherApp.add("x");
        start("a", "b");
        plan.busy("x", now);
        run(CameraPlan.FORWARD_MS - 100);
        assertTrue("first it must be sure", opened.isEmpty());
        run(5_000);
        assertEquals(2, pictures.size());
        assertFalse(plan.otherApp(now));
        run(60_000);
        assertEquals(1, (int) opened.get("a"));
    }

    @Test
    public void withoutAWordFromThePlayerThatNeedsATap() {
        plan.startsAlone();
        otherApp.add("x");
        start("a");
        plan.busy("x", now);
        run(120_000);
        assertTrue(opened.isEmpty());
        assertEquals(SourceState.PAUSED, told.get("a"));
    }

    @Test
    public void startedWithTheCarWhileItDrivesBackwards() {
        for (boolean another : new boolean[]{true, false}) {
            CameraPlanTest t = new CameraPlanTest();
            t.car = Reversing.YES;
            t.plan.startsAlone();
            t.plan.reversing(t.car, t.now);
            t.start("a", "b");
            if (another) {
                t.otherApp.add("x");
                t.plan.busy("x", t.now);
            }
            t.run(40_000);
            assertTrue(t.opened.isEmpty());
            assertTrue(t.plan.otherApp(t.now));
            assertEquals(SourceState.PAUSED, t.told.get("a"));
            t.car = Reversing.NO;
            t.run(CameraPlan.FORWARD_MS - 200);
            assertTrue("the view may still be on the screen", t.opened.isEmpty());
            t.run(5_000);
            assertEquals(2, t.pictures.size());
        }
    }

    /** The owner has tested that; Radar may help while the car drives backwards. */
    @Test
    public void onceBegunReversingAloneClosesNothing() {
        car = Reversing.NO;
        plan.startsAlone();
        start("a", "b");
        run(5_000);
        car = Reversing.YES;
        run(20_000);
        assertEquals(2, pictures.size());
        assertEquals(1, (int) opened.get("a"));
    }

    @Test
    public void anAppThatComesLaterPausesRadarOnlyUntilTheCarGoesForward() {
        car = Reversing.NO;
        start("a", "b");
        run(5_000);
        car = Reversing.YES;
        otherAppTakes("x");
        run(30_000);
        assertTrue(open.isEmpty());
        assertEquals(SourceState.PAUSED, told.get("a"));
        car = Reversing.NO;
        run(CameraPlan.FORWARD_MS - 200);
        assertTrue(open.isEmpty());
        run(5_000);
        assertEquals("it goes on although the other app keeps its camera", 2, pictures.size());
    }

    @Test
    public void aCameraThatWasTakenFromUsNeedsATapInAnyCase() {
        car = Reversing.NO;
        start("a", "b");
        run(5_000);
        otherAppTakes("a");
        opened.clear();
        run(60_000);
        assertTrue(opened.isEmpty());
        assertEquals(SourceState.LOST, told.get("a"));
        assertEquals(SourceState.PAUSED, told.get("b"));
    }

    /** The camera card of the launcher that Radar is built into. */
    @Test
    public void theCameraOfOurOwnLauncherIsNoOtherApp() {
        start("a", "b");
        run(5_000);
        for (int i = 0; i < 3; i++) {
            plan.own("x", now);
            otherAppTakes("x");
            run(20_000);
            assertFalse(plan.otherApp(now));
            plan.own(null, now);
            run(400); // The launcher has said it before the camera was really closed.
            otherAppGives("x");
            run(3_000);
        }
        assertEquals(2, pictures.size());
        assertEquals(1, (int) opened.get("a"));
        otherAppTakes("x");
        run(5_000);
        assertTrue("now it is another app", open.isEmpty());
    }

    @Test
    public void theWordAboutOurOwnCameraMayComeLate() {
        start("a", "b");
        run(5_000);
        otherAppTakes("x");
        run(300);
        assertTrue(open.isEmpty());
        plan.own("x", now);
        run(8_000);
        assertEquals(2, pictures.size());
        otherAppTakes("y");
        assertTrue("every other camera still counts", plan.otherApp(now));
        plan.own("z", now);
        run(8_000);
        assertTrue(open.isEmpty());
    }

    @Test
    public void ourOwnCameraIsNotOpenedTwice() {
        plan.own("a", now);
        otherApp.add("a");
        plan.watching(now);
        plan.add("a", Place.REAR, now);
        plan.add("b", Place.FRONT, now);
        plan.busy("a", now);
        now += CameraPlan.SETTLE_MS;
        run(10_000);
        assertEquals(SourceState.IN_USE, told.get("a"));
        assertEquals(SourceState.RUNNING, told.get("b"));
    }

    @Test
    public void aRestingCameraThatWasTakenNeedsATap() {
        fits = 1;
        start("a", "b");
        run(20_000);
        String resting = open.containsKey("a") ? "b" : "a";
        while (open.containsKey(resting) || !pictures.contains(resting.equals("a") ? "b" : "a")) run(50);
        otherAppTakes(resting);
        run(2_000);
        assertEquals(SourceState.IN_USE, told.get(resting));
        otherAppGives(resting);
        opened.clear();
        run(20_000);
        assertFalse(opened.containsKey(resting));
    }

    @Test
    public void aCameraInUseFromTheStartDoesNotHoldUpTheOthers() {
        otherApp.add("a");
        plan.watching(now);
        plan.add("a", Place.REAR, now);
        plan.add("b", Place.FRONT, now);
        plan.busy("a", now);
        now += CameraPlan.SETTLE_MS;
        run(5_000);
        assertEquals(SourceState.IN_USE, told.get("a"));
        assertEquals(SourceState.RUNNING, told.get("b"));
    }

    @Test
    public void theImportantViewStaysOpen() {
        fits = 2;
        start("rear", "front", "left", "right");
        run(20_000);
        plan.prefer(EnumSet.of(Place.REAR));
        run(3_000);
        assertTrue(pictures.contains("rear"));
        openMs.clear();
        run(60_000);
        assertEquals(60_000, (long) openMs.get("rear"));
        assertTrue(openMs.get("front") > 10_000 && openMs.get("left") > 10_000 && openMs.get("right") > 10_000);
        plan.prefer(EnumSet.noneOf(Place.class));
        assertTurns(2, "rear", "front", "left", "right");
    }

    @Test
    public void heatLeavesOneCamera() {
        start("a", "b", "c");
        run(5_000);
        plan.cap(1);
        run(1_000);
        assertEquals(1, open.size());
        assertTurns(1, "a", "b", "c");
        plan.uncap();
        run(5_000);
        assertEquals(3, pictures.size());
    }

    @Test
    public void anUnpluggedCameraComesBackByItself() {
        start("a", "usb");
        run(3_000);
        plan.external("usb");
        otherAppTakes("usb"); // Android tells it in the same way.
        otherApp.clear();
        assertEquals(SourceState.LOST, told.get("usb"));
        plan.unplugged("usb");
        assertEquals(SourceState.MISSING, told.get("usb"));
        run(10_000);
        assertFalse(open.containsKey("usb"));
        plan.free("usb", now);
        run(1_000);
        assertEquals(SourceState.RUNNING, told.get("usb"));
        run(3_000);
        otherAppTakes("a");
        plan.unplugged("a");
        assertEquals("a fixed camera was taken", SourceState.LOST, told.get("a"));
    }

    @Test
    public void aServiceWithoutAnswerEnds() {
        plan.watching(0);
        plan.add("a", Place.REAR, 0);
        plan.step(0);
        plan.step(CameraPlan.OPEN_LIMIT_MS - 1);
        assertEquals(SourceState.OPENING, told.get("a"));
        plan.step(CameraPlan.OPEN_LIMIT_MS);
        assertEquals(SourceState.FAILED, told.get("a"));
        assertFalse("released", open.containsKey("a"));
        plan.running("a", CameraPlan.OPEN_LIMIT_MS + 1);
        assertEquals("too late", SourceState.FAILED, told.get("a"));
    }

    @Test
    public void aMissingClosedAnswerDoesNotStopTheTurns() {
        plan.watching(0);
        plan.add("a", Place.REAR, 0);
        plan.add("b", Place.FRONT, 0);
        plan.cap(1);
        plan.step(0);
        plan.running("a", 10);
        plan.picture("a", 20);
        plan.step(20 + CameraPlan.TURN_MS);
        assertEquals(SourceState.RESTING, told.get("a"));
        assertFalse(open.containsKey("b"));
        plan.step(20 + CameraPlan.TURN_MS + CameraPlan.CLOSE_LIMIT_MS);
        assertTrue(open.containsKey("b"));
    }
}
