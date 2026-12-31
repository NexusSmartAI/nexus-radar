/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.around.AroundThing;
import com.hadesvault.radar.core.car.Situation;
import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Detector;
import com.hadesvault.radar.core.detect.DetectorException;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.PostProcessTest;
import com.hadesvault.radar.core.detect.WideView;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.feature.Feature;
import com.hadesvault.radar.core.feature.FeatureId;
import com.hadesvault.radar.core.feature.Features;
import com.hadesvault.radar.core.feature.Hints;
import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.feature.Sight;
import com.hadesvault.radar.core.feature.Thresholds;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.RawFrame;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.core.source.SourceState;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

public class EngineTest {
    private static final String ID = "cam:0";
    private final ArrayDeque<Runnable> worker = new ArrayDeque<>();
    private final List<String> faults = new ArrayList<>();
    private long now;

    private final Engine engine = new Engine(worker::add, () -> now,
            new Engine.Listener() {
                @Override
                public void onChange() {
                }

                @Override
                public void onFault(String tag, Throwable t) {
                    faults.add(tag);
                }
            }, only(FeatureId.CLOSE_OBJECTS));

    /** One real feature. CLOSE_OBJECTS needs the detector, so these tests see only what the detector does. */
    private static List<Feature> only(FeatureId id) {
        List<Feature> out = new ArrayList<>();
        for (Feature f : Features.create()) {
            if (f.id() == id) out.add(f);
        }
        assertFalse(out.isEmpty());
        return out;
    }

    public EngineTest() {
        SourceConfig c = new SourceConfig(ID);
        c.checked = true;
        engine.sources(Collections.singletonList(c));
        engine.motion(new Motion(0, Motion.Choice.NONE));
    }

    /** Test double; exists only in the tests. */
    private class Scripted implements Detector {
        int calls;
        int closed;
        boolean broken;
        byte first;
        boolean keepsShape;
        String size;
        long takes = 50;

        @Override
        public int inputWidth() {
            return 4;
        }

        @Override
        public int inputHeight() {
            return 2;
        }

        @Override
        public int detect(byte[] rgb, int width, int height, Detection[] out) throws DetectorException {
            calls++;
            first = rgb[0];
            size = width + "x" + height;
            assertEquals(24, rgb.length);
            if (broken) throw new DetectorException("test");
            now += takes;
            out[0].set(PostProcessTest.PERSON, 0.9f, 0.4f, 0.2f, 0.6f, 0.95f);
            return 1;
        }

        @Override
        public boolean keepsShape() {
            return keepsShape;
        }

        @Override
        public void close() {
            closed++;
        }
    }

    /** Test double: a picture with one brightness. */
    private static class Picture implements RawFrame {
        private final int value;

        Picture(int value) {
            this.value = value;
        }

        @Override
        public int width() {
            return 4;
        }

        @Override
        public int height() {
            return 2;
        }

        @Override
        public void rgb(byte[] out, int w, int h) {
            Arrays.fill(out, (byte) value);
        }

        @Override
        public void grey(byte[] out, int w, int h) {
            Arrays.fill(out, (byte) value);
        }

        @Override
        public void argb(int[] out, int w, int h) {
            Arrays.fill(out, value);
        }
    }

    private void work() {
        while (!worker.isEmpty()) worker.poll().run();
    }

    /** The next look can follow at once, so a queue whose detector is slow is never empty. */
    private void turn() {
        for (int n = worker.size(); n > 0; n--) worker.poll().run();
    }

    private boolean frame(int value) {
        return engine.offer(ID, new Picture(value));
    }

    @Test
    public void runsFromPictureToAlert() {
        Scripted d = new Scripted();
        assertFalse("not loaded", frame(1));
        engine.detector(PostProcessTest.LABELS, () -> d);
        work();
        assertEquals(Engine.State.READY, engine.state());
        for (int i = 0; i < 3; i++) {
            assertEquals("near and sure: shown at the first look", i == 0 ? 0 : 1, engine.scene(ID).count);
            now += 400;
            assertTrue(frame(7));
            work();
        }
        assertEquals(7, d.first);
        Scene copy = new Scene();
        engine.scene(ID).copyTo(copy);
        assertEquals(1, copy.count);
        assertEquals(AlertLevel.DANGER, engine.alert().level);
        assertEquals(Kind.PERSON, engine.alert().kind);
        assertEquals(AlertLevel.DANGER, engine.takeTone());
        assertEquals(AlertLevel.NONE, engine.takeTone());
        engine.close();
        work();
        assertEquals(1, d.closed);
        assertEquals(0, engine.scene(ID).count);
        assertFalse(frame(1));
    }

    @Test
    public void onePictureWaitsReadyWhileTheDetectorWorksOrRests() {
        Scripted d = new Scripted();
        engine.detector(PostProcessTest.LABELS, () -> d);
        work();
        assertTrue(frame(1));
        assertTrue("ready for the next look", frame(2));
        assertFalse("not newer", frame(3));
        work();
        assertEquals("it rests", 1, d.calls);
        now += 500;
        assertTrue("the newest one counts", frame(4));
        work();
        assertEquals(4, d.first);
        assertEquals(2, d.calls);
    }

    /** The detector does not wait for a picture after a look: the next one was made ready meanwhile. */
    @Test
    public void theNextLookBeginsAtOnce() {
        Shaped d = new Shaped();
        d.takes = 200;
        Engine e = two(Place.FRONT, Place.LEFT);
        e.detector(PostProcessTest.LABELS, () -> d);
        looker.poll().run();
        Place[] both = {Place.FRONT, Place.LEFT};
        pictures(e, both);
        for (int i = 0; i < 20; i++) {
            now += 50;
            pictures(e, both);
            assertEquals("the next one waits for the detector", 1, looker.size());
            looker.poll().run();
            work();
        }
        assertEquals(20, d.calls);
        assertEquals("the two take turns", 10, looks.stream().filter(s -> s.startsWith("FRONT")).count());
    }

    /** The recorder gives pictures only now and then. The detector goes on with the views that it has not looked at in the last one. */
    @Test
    public void theLastPictureServesTheOtherViews() {
        Shaped d = new Shaped();
        d.takes = 200;
        Place[] all = {Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT};
        Engine e = two(all);
        e.detector(PostProcessTest.LABELS, () -> d);
        looker.poll().run();
        pictures(e, all);
        long taken = now - 40;
        for (int i = 0; i < 8; i++) {
            for (Place p : all) {
                RawFrame last = new Picture(60) {
                    @Override
                    public long takenMs() {
                        return taken;
                    }
                };
                if (e.wants("rec:" + p, taken)) assertTrue(e.again("rec:" + p, last));
                else assertFalse(e.again("rec:" + p, last));
            }
            if (!looker.isEmpty()) looker.poll().run();
            work();
        }
        assertEquals("each one once: " + looks, 4, looks.size());
        assertEquals("[FRONT, LEFT, REAR, RIGHT]", places().toString());
    }

    /** Reading and looking take the worker longer than the four views of one picture are on their way. */
    @Test
    public void theLastPictureServesTheMarksOfEachView() {
        Place[] all = {Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT};
        Engine e = two(all);
        for (int round = 1; round <= 10; round++) {
            Street last = new Street(140 + round % 3, 60, now);
            for (Place p : all) e.offer("rec:" + p, last);
            for (int nap = 0; nap < 40; nap++) {
                now += 10;
                work();
                for (Place p : all) if (e.wants("rec:" + p, last.taken)) assertTrue(e.again("rec:" + p, last));
            }
            for (Place p : all) assertEquals(p + " once for each picture", round, (int) greys.get(p));
        }
        now += Engine.OLD_MS;
        Street old = new Street(140, 60, now - Engine.OLD_MS - 1);
        for (Place p : all) {
            assertFalse(e.wants("rec:" + p, old.taken) || e.offer("rec:" + p, old) || e.again("rec:" + p, old));
        }
        assertTrue(faults.toString(), faults.isEmpty());
    }

    /** One of four cameras gives pictures that nobody can read. */
    @Test
    public void aCameraThatCannotBeReadStopsOnlyItself() {
        Shaped d = new Shaped();
        d.takes = 200;
        Place[] all = {Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT};
        Engine e = two(all);
        e.detector(PostProcessTest.LABELS, () -> d);
        looker.poll().run();
        for (long end = now + 30_000; now < end; now += 40) {
            for (Place p : all) {
                e.offer("rec:" + p, p != Place.LEFT ? new Street(140 + frames++ / 7 % 2) : new Street(140) {
                    @Override
                    public void rgb(byte[] out, int w, int h) {
                        throw new IllegalArgumentException("form");
                    }
                });
            }
            if (!looker.isEmpty()) looker.poll().run();
            work();
        }
        assertEquals("[FRONT, REAR, RIGHT]", places().toString());
        assertTrue("the others share its looks: " + looks.size(), looks.size() > 100);
        assertTrue("it is tried again now and then: " + faults.size(), faults.size() >= 5 && faults.size() <= 31);
    }

    /** The decoder of the player can hang, and then its thread is left behind. */
    @Test
    public void aSourceThatHangsHoldsUpOnlyItself() throws Exception {
        Engine e = two(Place.FRONT);
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch free = new CountDownLatch(1);
        Thread old = new Thread(() -> e.offer("rec:FRONT", new Street(140) {
            @Override
            public void grey(byte[] out, int w, int h) {
                inside.countDown();
                try {
                    free.await();
                } catch (InterruptedException x) {
                    throw new IllegalStateException(x);
                }
                Arrays.fill(out, (byte) 0);
            }
        }));
        old.start();
        inside.await();
        for (int i = 1; i <= 40; i++) {
            now += 100;
            e.offer("rec:FRONT", new Street(140 + i % 5));
            work();
            assertEquals("after " + i * 100 + " ms", i * 100 > LookStore.STUCK_MS, greys.containsKey(Place.FRONT));
        }
        int before = greys.get(Place.FRONT);
        free.countDown();
        old.join();
        work();
        assertEquals("what it has read is not used", before, (int) greys.get(Place.FRONT));
        now += 200;
        assertTrue(e.offer("rec:FRONT", new Street(140)));
        work();
        assertEquals(before + 1, (int) greys.get(Place.FRONT));
    }

    /** A look that took very long, or a night in the middle of it: what was seen then says nothing about now. */
    @Test
    public void aVeryOldAnswerIsNotUsed() {
        for (long late : new long[]{500, 15_000, 3_600_000}) {
            Shaped d = new Shaped();
            d.takes = late;
            d.thing = CLOSE;
            Engine e = two(Place.FRONT);
            e.motion(new Motion(0, Motion.Choice.NONE));
            lost = 0;
            e.detector(PostProcessTest.LABELS, () -> d);
            looker.poll().run();
            for (int i = 0; i < 3; i++) {
                now += 300;
                e.offer("rec:FRONT", new Street(140));
                while (!looker.isEmpty()) looker.poll().run();
                work();
            }
            boolean good = late <= Engine.ANSWER_MOST_MS;
            assertEquals(late + " ms", good ? 1 : 0, e.scene("rec:FRONT").count);
            assertEquals(good, e.alert().level != AlertLevel.NONE);
            assertEquals(good, e.takeTone() != AlertLevel.NONE);
            assertEquals(good ? 0 : d.calls, lost);
        }
    }

    /** The picture of the look can be newer than the last one of the marks. Then its answer must not go back to that one. */
    @Test
    public void theMarksGoOnWithThePictureOfTheLookWhenItIsNewer() {
        Detection here = PostProcessTest.d(PostProcessTest.PERSON, 0, 0.45f, 0.3f, 0.55f, 0.9f);
        Detection there = PostProcessTest.d(PostProcessTest.PERSON, 0, 0.48f, 0.3f, 0.58f, 0.9f);
        float to = found(there);
        int moved = Math.round((to - found(here)) * Sight.GREY_W);
        assertTrue(moved > 5);
        Shaped d = new Shaped();
        d.thing = here;
        Engine e = seen(d);
        Scene s = e.scene("rec:FRONT");
        // The worker has not even begun with one picture when the detector has looked at the next one.
        now += 400;
        e.offer("rec:FRONT", new Street(140));
        looker.poll().run();
        now += 400;
        d.thing = there;
        Street next = new Street(140 + moved);
        e.offer("rec:FRONT", next);
        looker.poll().run();
        work();
        assertEquals(to, s.boxes[0], 2f / Sight.GREY_W);
        assertEquals(next.taken, s.placedMs);
        now += 100;
        e.offer("rec:FRONT", new Street(140 + moved + 6));
        work();
        assertEquals(to + 6f / Sight.GREY_W, s.boxes[0], 2f / Sight.GREY_W);
    }

    private static final Detection CLOSE = PostProcessTest.d(PostProcessTest.PERSON, 0, 0.35f, 0.02f, 0.65f, 0.99f);

    /** The left side of this thing in the whole picture. */
    private float found(Detection thing) {
        Shaped d = new Shaped();
        d.thing = thing;
        return seen(d).scene("rec:FRONT").boxes[0];
    }

    private Engine seen(Shaped d) {
        d.takes = 0;
        Engine e = two(Place.FRONT);
        e.detector(PostProcessTest.LABELS, () -> d);
        looker.poll().run();
        for (int i = 0; i < 4; i++) {
            now += 400;
            e.offer("rec:FRONT", new Street(140));
            looker.poll().run();
            work();
        }
        assertEquals(1, e.scene("rec:FRONT").count);
        return e;
    }

    /** A detector that has worked can work again, for example when the player had no memory for a moment. */
    @Test
    public void aDetectorThatHasWorkedIsOpenedAgain() {
        Shaped d = new Shaped();
        d.takes = 0;
        int[] opened = {0};
        boolean[] works = {true};
        Engine e = two(Place.FRONT);
        assertFalse(e.watches());
        e.detector(PostProcessTest.LABELS, () -> {
            opened[0]++;
            if (!works[0]) throw new DetectorException("no memory");
            return d;
        });
        seconds(e, 5);
        assertTrue(e.watches());
        d.fails = true;
        seconds(e, 2);
        assertEquals(Engine.State.FAILED, e.state());
        assertFalse("nobody may believe that a side is watched", e.watches());
        seconds(e, 7);
        assertEquals("a pause first", 1, opened[0]);
        d.fails = false;
        seconds(e, 5);
        assertEquals(2, opened[0]);
        assertEquals(Engine.State.READY, e.state());
        assertTrue(e.watches());
        d.fails = true;
        works[0] = false;
        minutes(e, 60);
        assertEquals("not for ever", 1 + Engine.REOPEN_MS.length, opened[0]);
        assertEquals(Engine.State.FAILED, e.state());
    }

    @Test
    public void afterALongGoodTimeTheTriesBeginAnew() {
        Shaped d = new Shaped();
        d.takes = 0;
        int[] opened = {0};
        Engine e = two(Place.FRONT);
        e.detector(PostProcessTest.LABELS, () -> {
            opened[0]++;
            return d;
        });
        seconds(e, 5);
        for (int i = 1; i <= 8; i++) {
            d.fails = true;
            seconds(e, 2);
            d.fails = false;
            minutes(e, 11);
            assertEquals(1 + i, opened[0]);
        }
    }

    /** A hanging look ends after all: its detector is closed and a new one goes on. */
    @Test
    public void afterAHangADetectorIsOpenedAgain() {
        Shaped d = new Shaped();
        d.takes = 0;
        int[] opened = {0};
        Engine e = two(Place.FRONT);
        e.detector(PostProcessTest.LABELS, () -> {
            opened[0]++;
            return d;
        });
        seconds(e, 5);
        while (looker.isEmpty()) {
            now += 50;
            e.offer("rec:FRONT", new Street(140 + frames++ / 7 % 2));
            work();
        }
        for (long i = 0; i < Engine.HANG_MS / 250 + 4; i++) tick(e, 250);
        assertEquals(Engine.State.FAILED, e.state());
        for (int i = 0; i < 4 * 60; i++) tick(e, 250);
        assertEquals("its thread is not free", 1, opened[0]);
        while (!looker.isEmpty()) looker.poll().run();
        assertEquals("all tries that waited are one", 2, opened[0]);
        assertEquals(1, d.closed);
        seconds(e, 2);
        assertTrue(e.watches());
    }

    /** Pictures and looks as in the app, with both threads. */
    private void seconds(Engine e, int n) {
        run(e, n * 10, 100);
    }

    /** The same with few pictures. */
    private void minutes(Engine e, int n) {
        run(e, n * 60, 1000);
    }

    private void run(Engine e, int steps, int each) {
        for (int i = 0; i < steps; i++) {
            now += each;
            e.offer("rec:FRONT", new Street(140 + frames++ / 7 % 2));
            if (i % 3 == 0) e.tick();
            while (!looker.isEmpty()) looker.poll().run();
            work();
        }
    }

    /** The car drives off, so the feature for things close to it rests. Nothing may stay red without an alert. */
    @Test
    public void theColourGoesWithTheAlert() {
        Shaped d = new Shaped();
        d.takes = 0;
        d.thing = CLOSE;
        Engine e = two(Place.LEFT);
        e.motion(new Motion(0, Motion.Choice.NONE));
        e.detector(PostProcessTest.LABELS, () -> d);
        looker.poll().run();
        for (int i = 0; i < 20; i++) {
            now += 200;
            e.offer("rec:LEFT", new Street(140 + i % 2));
            while (!looker.isEmpty()) looker.poll().run();
            work();
        }
        Scene s = e.scene("rec:LEFT");
        assertEquals(1, s.count);
        assertTrue(s.levels[0].compareTo(AlertLevel.WARNING) >= 0);
        long changes = s.changes();
        e.motion(new Motion(60, Motion.Choice.NONE));
        e.tick();
        work();
        assertEquals("the mark stays", 1, s.count);
        assertEquals(AlertLevel.NONE, s.levels[0]);
        assertTrue("so it is drawn again", s.changes() > changes);
        tick(e, Thresholds.HOLD_MS + 1);
        assertEquals("its words a moment later", AlertLevel.NONE, e.alert().level);
    }

    /** The same picture comes again when a video stops, or when the source gives its last one once more. */
    @Test
    public void noPictureIsLookedAtTwice() {
        Shaped d = new Shaped();
        Engine e = two(Place.FRONT);
        e.detector(PostProcessTest.LABELS, () -> d);
        looker.poll().run();
        long taken = now;
        for (int i = 0; i < 10; i++) {
            now += 100;
            e.offer("rec:FRONT", new Picture(50) {
                @Override
                public long takenMs() {
                    return taken;
                }
            });
            while (!looker.isEmpty()) looker.poll().run();
            work();
        }
        assertEquals(1, d.calls);
        e.offer("rec:FRONT", new Street(140));
        looker.poll().run();
        assertEquals(2, d.calls);
    }

    @Test
    public void aReadyPictureOfAViewThatIsGoneIsForgotten() {
        Shaped d = new Shaped();
        d.takes = 200;
        Engine e = two(Place.FRONT, Place.LEFT);
        e.detector(PostProcessTest.LABELS, () -> d);
        looker.poll().run();
        pictures(e, Place.FRONT, Place.LEFT);
        now += 50;
        pictures(e, Place.FRONT, Place.LEFT);
        // The first one is in the detector, the other one waits.
        e.sources(Collections.singletonList(config("rec:REAR", Place.REAR)));
        e.state("rec:REAR", SourceState.RUNNING);
        looker.poll().run();
        work();
        assertTrue(looker.isEmpty());
        assertEquals(0, d.calls);
        for (int i = 0; i < 5; i++) {
            now += 200;
            pictures(e, Place.REAR);
            while (!looker.isEmpty()) looker.poll().run();
            work();
        }
        assertEquals("[REAR]", places().toString());
        assertTrue(d.calls >= 4);
        // One that has waited too long, because the pictures have stopped, is not looked at either.
        int before = d.calls;
        d.takes = 0;
        pictures(e, Place.REAR);
        looker.poll().run();
        pictures(e, Place.REAR);
        now += 5000;
        e.tick();
        while (!looker.isEmpty()) looker.poll().run();
        assertEquals(before + 1, d.calls);
        assertTrue(faults.toString(), faults.isEmpty());
    }

    private java.util.Set<String> places() {
        java.util.Set<String> out = new java.util.TreeSet<>();
        for (String s : looks) out.add(s.substring(0, s.indexOf(' ')));
        return out;
    }

    @Test
    public void theSituationDecidesAndReversingIsSeenAtOnce() {
        Shaped d = new Shaped();
        d.takes = 250;
        d.thing = PostProcessTest.d(PostProcessTest.PERSON, 0, 0.47f, 0.45f, 0.5f, 0.6f); // Far, so it changes nothing.
        Place[] all = {Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT};
        Engine e = two(all);
        e.detector(PostProcessTest.LABELS, () -> d);
        looker.poll().run();
        e.motion(new Motion(50, Motion.Choice.NONE));
        for (int i = 0; i < 100; i++) {
            now += 30;
            e.tick();
            pictures(e, all);
            while (!looker.isEmpty()) looker.poll().run();
            work();
        }
        assertTrue(looks.toString(), percent("FRONT") >= 38 && percent("FRONT") <= 50);
        looks.clear();
        e.reversing(true);
        for (int i = 0; i < 100; i++) {
            now += 30;
            pictures(e, all);
            while (!looker.isEmpty()) looker.poll().run();
            work();
            if (i == 1) assertTrue(looks.toString(), places().contains("REAR"));
        }
        assertEquals(50, percent("REAR"), 3);
    }

    private long percent(String place) {
        return 100 * looks.stream().filter(s -> s.startsWith(place)).count() / looks.size();
    }

    @Test
    public void givesUpAfterThreeFailures() {
        Scripted d = new Scripted();
        d.broken = true;
        engine.detector(PostProcessTest.LABELS, () -> d);
        work();
        for (int i = 0; i < 6; i++) {
            now += 1000;
            frame(1);
            work();
        }
        assertEquals(Engine.State.FAILED, engine.state());
        assertEquals(3, d.calls);
        assertEquals(1, d.closed);
        assertEquals("[detect, detect, detector]", faults.toString());
    }

    @Test
    public void pictureKeepsItsShapeWhenTheModelWantsIt() {
        for (boolean keeps : new boolean[]{true, false}) {
            Scripted d = new Scripted();
            d.keepsShape = keeps;
            Engine e = new Engine(worker::add, () -> now, engineListener(), only(FeatureId.CLOSE_OBJECTS));
            e.sources(Collections.singletonList(config(ID, Place.REAR)));
            e.detector(PostProcessTest.LABELS, () -> d);
            work();
            // The input is 4x2.
            e.offer(ID, new Picture(1) {
                @Override
                public int width() {
                    return 480;
                }

                @Override
                public int height() {
                    return 480;
                }
            });
            work();
            assertEquals(keeps ? "2x2" : "4x2", d.size);
        }
    }

    private Engine.Listener engineListener() {
        return new Engine.Listener() {
            @Override
            public void onChange() {
            }

            @Override
            public void onFault(String tag, Throwable t) {
                faults.add(tag);
            }
        };
    }

    /** A detection that takes most of a second must neither stop the plain features nor look like a fault. */
    @Test
    public void slowDetectionBecomesRarer() {
        Scripted d = new Scripted();
        d.takes = 900;
        Engine e = plain();
        e.sources(Collections.singletonList(config("cam:1", Place.LEFT)));
        e.state("cam:1", SourceState.RUNNING);
        e.detector(PostProcessTest.LABELS, () -> d);
        work();
        long start = now;
        boolean stopped = false;
        while (now < start + 30_000) {
            now += 33;
            e.offer("cam:1", new Picture(50));
            stopped |= now > start + 5000 && e.flow("cam:1") != StallWatch.State.RUNNING;
            work();
        }
        // One thread of four cores is allowed all the time.
        assertTrue(d.calls + "", d.calls >= 25 && d.calls <= 33);
        // Here both share one thread, so between two looks there is little time; in the app each has its own.
        assertTrue(dark.log.size() + "", dark.log.size() >= d.calls);
        assertFalse(stopped);
    }

    /** A detector that always finds one still person. While it works, all cameras go on giving pictures. */
    private Engine shared(int cameras, long[] cost) {
        worker.clear(); // The one before never ends.
        Engine[] e = {new Engine(worker::add, () -> now, engineListener(), only(FeatureId.CLOSE_OBJECTS))};
        List<SourceConfig> all = new ArrayList<>();
        for (int i = 0; i < cameras; i++) all.add(config("cam:" + i, Place.values()[i]));
        e[0].sources(all);
        for (SourceConfig c : all) e[0].state(c.id, SourceState.RUNNING);
        e[0].detector(PostProcessTest.LABELS, () -> new Scripted() {
            @Override
            public int detect(byte[] rgb, int width, int height, Detection[] out) throws DetectorException {
                long end = now + cost[0];
                for (; now + 33 < end; now += 33) offerAll(e[0], cameras);
                now = end - takes;
                return super.detect(rgb, width, height, out);
            }
        });
        work();
        return e[0];
    }

    private static void offerAll(Engine e, int cameras) {
        for (int i = 0; i < cameras; i++) e.offer("cam:" + i, new Picture(50));
    }

    /** Runs, and tells which part of the time was "running" and in which part of that a camera did not show the person. */
    private float[] watch(Engine e, int cameras, long ms) {
        int looks = 0;
        int running = 0;
        int missed = 0;
        for (long end = now + ms; now < end; now += 33) {
            offerAll(e, cameras);
            turn();
            for (int i = 0; i < cameras; i++) {
                looks++;
                StallWatch.State flow = e.flow("cam:" + i);
                assertTrue(flow + "", flow == StallWatch.State.RUNNING || flow == StallWatch.State.TOO_SLOW);
                if (flow != StallWatch.State.RUNNING) continue;
                running++;
                if (e.scene("cam:" + i).count == 0) missed++;
            }
        }
        return new float[]{(float) running / looks, running == 0 ? 0 : (float) missed / running};
    }

    /** "Running" and yet never showing anything would be the worst fault of all. */
    @Test
    public void aStillPersonIsShownOrDetectionIsNotCalledRunning() {
        for (int cameras = 1; cameras <= 4; cameras++) {
            for (long takes = 100; takes <= 1500; takes += 50) {
                Engine e = shared(cameras, new long[]{takes});
                watchAny(e, cameras, 30_000);
                float[] r = watch(e, cameras, 30_000);
                String at = cameras + " cameras, " + takes + " ms: ";
                assertEquals(at + "missed", 0, r[1], 0);
                // Nobody can use such answers, or everybody can; between them it depends on the share of the view.
                if (cameras == 1 ? takes < 1600 : takes <= 350) assertEquals(at + "running", 1, r[0], 0);
                if (takes > 4200 / cameras) assertEquals(at + "running", 0, r[0], 0);
            }
        }
        assertTrue(faults.toString(), faults.isEmpty());
    }

    @Test
    public void detectionIsRunningAgainWhenItGetsFaster() {
        long[] takes = {1000};
        Engine e = shared(4, takes);
        watchAny(e, 4, 20_000);
        assertEquals(StallWatch.State.TOO_SLOW, e.flow("cam:0"));
        takes[0] = 60;
        watchAny(e, 4, 20_000);
        assertEquals(1, watch(e, 4, 5000)[0], 0);
    }

    /** Four views of a recorder on a player that needs 0.8 seconds for each look, after the time in which its speed is measured. */
    private Engine slow(boolean measured) {
        now = 1000;
        List<SourceConfig> all = new ArrayList<>();
        for (Place p : SourceConfig.RECORDER_PLACES) {
            SourceConfig c = SourceConfig.recorder(p);
            c.laid = !measured;
            c.series = measured ? "" : "dvr/cam/@";
            all.add(c);
        }
        worker.clear();
        Engine e = new Engine(worker::add, () -> now, engineListener(), only(FeatureId.CLOSE_OBJECTS));
        e.sources(all);
        for (SourceConfig c : all) e.state(c.id, SourceState.RUNNING);
        e.detector(PostProcessTest.LABELS, () -> new Scripted() {
            @Override
            public int detect(byte[] rgb, int width, int height, Detection[] out) throws DetectorException {
                long end = now + 800;
                for (; now + 100 < end; now += 100) for (SourceConfig c : all) e.offer(c.id, new Picture(50));
                now = end;
                out[0].set(PostProcessTest.PERSON, 0.9f, 0.4f, 0.2f, 0.6f, 0.95f);
                return 1;
            }
        });
        work();
        flows(e, all, 8 * 60_000);
        return e;
    }

    /** What each view was called in this time. */
    private String flows(Engine e, List<SourceConfig> all, long ms) {
        StringBuilder out = new StringBuilder();
        List<java.util.Set<StallWatch.State>> seen = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) seen.add(java.util.EnumSet.noneOf(StallWatch.State.class));
        for (long end = now + ms; now < end; now += 100) {
            for (SourceConfig c : all) e.offer(c.id, new Picture(50));
            e.tick();
            turn();
            for (int i = 0; i < all.size(); i++) seen.get(i).add(e.flow(all.get(i).id));
        }
        for (int i = 0; i < all.size(); i++) out.append(all.get(i).place).append(seen.get(i)).append(' ');
        return out.toString().trim();
    }

    private static List<SourceConfig> four() {
        List<SourceConfig> all = new ArrayList<>();
        for (Place p : SourceConfig.RECORDER_PLACES) all.add(SourceConfig.recorder(p));
        return all;
    }

    /** The others are not looked at, and that is said as it is: neither watched nor broken. */
    @Test
    public void aSlowPlayerLeavesViewsOutAndSaysSo() {
        Engine e = slow(false);
        String now = flows(e, four(), 30_000);
        assertEquals("FRONT[RUNNING] REAR[SELDOM] LEFT[RUNNING] RIGHT[SELDOM]", now);
        e.reversing(true);
        String change = flows(e, four(), 6000);
        assertTrue(change, change.contains("REAR[STARTING, RUNNING") && !change.contains("NO_RESULTS") && !change.contains("TOO_SLOW"));
        now = flows(e, four(), 30_000);
        assertTrue(now, now.contains("REAR[RUNNING]"));
        assertFalse(now, now.contains("NO_RESULTS"));
        assertTrue(faults.toString(), faults.isEmpty());
    }

    /** The first player keeps all its views, however slow it is measured. */
    @Test
    public void noViewOfTheFirstPlayerIsEverLeftOut() {
        Engine e = slow(true);
        String now = flows(e, four(), 60_000);
        assertFalse(now, now.contains("SELDOM"));
        for (SourceConfig c : four()) assertEquals(now, 1, e.scene(c.id).count);
        assertTrue(faults.toString(), faults.isEmpty());
    }

    private void watchAny(Engine e, int cameras, long ms) {
        for (long end = now + ms; now < end; now += 33) {
            offerAll(e, cameras);
            turn();
        }
    }

    @Test
    public void switchedOffDetectionLeavesThePlainFeatures() {
        Engine e = plain();
        e.state("cam:2", SourceState.RUNNING);
        e.switchedOff();
        assertTrue(show(e, "cam:2", 5));
        assertEquals(AlertLevel.WARNING, e.alert().level);
        assertEquals(StallWatch.State.RUNNING, e.flow("cam:2"));
        assertEquals(Banner.DETECTION_OFF, Banner.of(SourceState.RUNNING, e.state(), e.flow("cam:2"), AlertLevel.NONE));
    }

    @Test
    public void missingLibraryIsAFailureAndNotACrash() {
        engine.detector(PostProcessTest.LABELS, () -> {
            throw new UnsatisfiedLinkError("test");
        });
        work();
        assertEquals(Engine.State.FAILED, engine.state());
        assertFalse(frame(1));
    }

    /** All features of this version together: the plain ones start before the detector and survive its fault. */
    @Test
    public void allPlainFeaturesGoOnWithoutADetector() {
        Engine e = new Engine(worker::add, () -> now, new Engine.Listener() {
            @Override
            public void onChange() {
            }

            @Override
            public void onFault(String tag, Throwable t) {
                faults.add(tag);
            }
        }, Features.create());
        e.sources(Collections.singletonList(config("cam:1", Place.REAR)));
        e.state("cam:1", SourceState.RUNNING);
        e.motion(new Motion(0, Motion.Choice.NONE));
        assertTrue("no detector", show(e, "cam:1", 50));
        e.detector(PostProcessTest.LABELS, () -> {
            throw new UnsatisfiedLinkError("test");
        });
        assertTrue("still loading", e.offer("cam:1", new Picture(50)) || show(e, "cam:1", 50));
        work();
        assertEquals(Engine.State.FAILED, e.state());
        for (int i = 0; i < 100; i++) {
            now += 100;
            show(e, "cam:1", 0);
            e.tick();
            work();
        }
        assertEquals("a dark lens is still noticed", FeatureId.LENS, e.alert().feature);
        assertEquals(0, e.scene("cam:1").count);
        assertEquals("[detector]", faults.toString());
        assertTrue(e.broken().isEmpty());
    }

    @Test
    public void badPictureDoesNotBlockTheNext() {
        Scripted d = new Scripted();
        engine.detector(PostProcessTest.LABELS, () -> d);
        work();
        assertFalse(engine.offer(ID, new Picture(1) {
            @Override
            public void rgb(byte[] out, int w, int h) {
                throw new IllegalArgumentException();
            }
        }));
        now += 1000;
        assertTrue(frame(1));
    }

    @Test
    public void closedBeforeLoading() {
        Scripted d = new Scripted();
        engine.detector(PostProcessTest.LABELS, () -> d);
        engine.close();
        work();
        assertEquals(0, d.closed);
        assertEquals(Engine.State.LOADING, engine.state());
    }

    /** Test double: a plain feature that warns about dark pictures, and fails when told so. */
    private static final class Dark implements Feature {
        boolean broken;
        final List<String> log = new ArrayList<>();

        @Override
        public FeatureId id() {
            return FeatureId.LENS;
        }

        @Override
        public void look(Sight s, Hints out) {
            log.add(s.source.id);
            if (broken) throw new IllegalStateException();
            assertEquals(Sight.GREY_W * Sight.GREY_H, s.grey.length);
            if (s.grey[0] < 10) out.add(AlertLevel.WARNING, null, 1);
        }

        @Override
        public void reset(String id) {
            log.add("reset " + id);
        }
    }

    private final Dark dark = new Dark();

    private Engine plain() {
        Engine e = new Engine(worker::add, () -> now, new Engine.Listener() {
            @Override
            public void onChange() {
            }

            @Override
            public void onFault(String tag, Throwable t) {
                faults.add(tag);
            }
        }, Collections.<Feature>singletonList(dark));
        e.sources(Arrays.asList(config("cam:1", Place.LEFT), config("cam:2", Place.RIGHT)));
        return e;
    }

    private static SourceConfig config(String id, Place place) {
        SourceConfig c = new SourceConfig(id);
        c.place = place;
        c.checked = true;
        return c;
    }

    private boolean show(Engine e, String id, int value) {
        now += 100;
        boolean taken = e.offer(id, new Picture(value));
        work();
        return taken;
    }

    @Test
    public void plainFeaturesWorkWithoutADetector() {
        Engine e = plain();
        assertTrue(show(e, "cam:1", 50));
        assertEquals(AlertLevel.NONE, e.alert().level);
        assertTrue(show(e, "cam:2", 5));
        assertEquals(AlertLevel.WARNING, e.alert().level);
        assertEquals("cam:2", e.alert().sourceId);
        assertEquals(AlertLevel.WARNING, e.takeTone());
        assertFalse("not a source", show(e, "cam:3", 5));
        now += 5000;
        e.tick();
        work();
        assertEquals("no picture, no alert", AlertLevel.NONE, e.alert().level);
    }

    @Test
    public void sourcesTakeTurns() {
        Engine e = plain();
        for (int i = 0; i < 6; i++) {
            now += 100;
            e.offer("cam:1", new Picture(50));
            e.offer("cam:2", new Picture(50));
            work();
        }
        assertEquals("[cam:1, cam:2, cam:1, cam:2, cam:1, cam:2]", dark.log.toString());
    }

    @Test
    public void changedSourceStartsFreshAndTheOtherGoesOn() {
        Engine e = plain();
        e.state("cam:1", SourceState.RUNNING);
        show(e, "cam:2", 5);
        dark.log.clear();
        SourceConfig changed = config("cam:1", Place.FRONT);
        e.sources(Arrays.asList(changed, config("cam:2", Place.RIGHT)));
        work();
        assertEquals("[reset cam:1]", dark.log.toString());
        assertEquals(SourceState.RUNNING, e.sourceState("cam:1"));
        e.tick();
        work();
        assertEquals(AlertLevel.WARNING, e.alert().level);
        e.sources(Collections.singletonList(changed));
        now += 1000;
        e.tick();
        work();
        assertEquals(AlertLevel.NONE, e.alert().level);
    }

    @Test
    public void switchedOffFeatureIsSilentAtOnce() {
        Engine e = plain();
        show(e, "cam:1", 5);
        e.tune(0.5f, Collections.<FeatureId>emptySet());
        now += 800;
        e.tick();
        work();
        assertEquals(AlertLevel.NONE, e.alert().level);
        assertEquals("[cam:1, reset cam:1]", dark.log.toString());
        show(e, "cam:1", 5);
        assertEquals(AlertLevel.NONE, e.alert().level);
    }

    @Test
    public void brokenFeatureIsStoppedAndReported() {
        Engine e = plain();
        dark.broken = true;
        for (int i = 0; i < 6; i++) show(e, "cam:1", 5);
        assertEquals("[feature_LENS, feature_LENS, feature_LENS]", faults.toString());
        assertTrue(e.broken().contains(FeatureId.LENS));
        assertTrue("the engine goes on", show(e, "cam:1", 5));
    }

    /** Test double: a picture with a pattern, so that it can be recognised as frozen. */
    private static final class Pattern extends Picture {
        private final int step;

        Pattern(int step) {
            super(0);
            this.step = step;
        }

        @Override
        public void grey(byte[] out, int w, int h) {
            for (int i = 0; i < out.length; i++) out[i] = (byte) ((i + step) % 100);
        }
    }

    /** A camera that gives its last picture for ever, with all features switched off or none at all. */
    @Test
    public void frozenPictureIsNotLive() {
        for (boolean setUp : new boolean[]{true, false}) {
            Engine e = setUp ? new Engine(worker::add, () -> now, new Engine.Listener() {
                @Override
                public void onChange() {
                }

                @Override
                public void onFault(String tag, Throwable t) {
                    faults.add(tag);
                }
            }, Collections.<Feature>emptyList()) : plain();
            e.sources(Collections.singletonList(config("cam:1", Place.REAR)));
            e.watchPictures();
            e.tune(0.5f, Collections.<FeatureId>emptySet());
            e.state("cam:1", SourceState.RUNNING);
            e.motion(new Motion(5, Motion.Choice.NONE));
            for (int i = 0; i < 30; i++) {
                now += 100;
                e.offer("cam:1", new Pattern(i));
                work();
                assertEquals(StallWatch.State.RUNNING, e.flow("cam:1"));
            }
            for (int i = 0; i < 30; i++) {
                now += 100;
                e.offer("cam:1", new Pattern(7));
                work();
            }
            assertEquals(StallWatch.State.FROZEN, e.flow("cam:1"));
            now += 100;
            e.offer("cam:1", new Pattern(8));
            work();
            assertEquals("it moves again", StallWatch.State.RUNNING, e.flow("cam:1"));
        }
        assertTrue(faults.isEmpty());
    }

    @Test
    public void featuresDoNotLookAtAFrozenPicture() {
        Engine e = plain();
        e.state("cam:1", SourceState.RUNNING);
        e.motion(new Motion(5, Motion.Choice.NONE));
        for (int i = 0; i < 30; i++) {
            now += 100;
            e.offer("cam:1", new Pattern(0)); // Its first point is dark, so the feature warns.
            work();
        }
        assertEquals(StallWatch.State.FROZEN, e.flow("cam:1"));
        assertTrue(dark.log.contains("reset cam:1"));
        assertEquals("an old alert must not stay", AlertLevel.NONE, e.alert().level);
    }

    @Test
    public void uncheckedSourceGivesNoAlert() {
        Engine e = plain();
        e.sources(Collections.singletonList(new SourceConfig("cam:1")));
        show(e, "cam:1", 5);
        assertEquals(AlertLevel.NONE, e.alert().level);
        assertFalse(dark.log.contains("cam:1"));
    }

    private final ArrayDeque<Runnable> looker = new ArrayDeque<>();
    private final List<String> looks = new ArrayList<>();
    private final Map<Place, Integer> greys = new EnumMap<>(Place.class);
    private int lost;
    private Situation situation;

    /** As in the app: the detector has its own thread. */
    private Engine two(Place... views) {
        now = 1000; // 0 means "never".
        Engine e = new Engine(worker::add, looker::add, (ms, work) -> { }, 8, () -> now, () -> -1, new Engine.Listener() {
            @Override
            public void onChange() {
            }

            @Override
            public void onFault(String tag, Throwable t) {
                faults.add(tag);
            }

            @Override
            public void onLook(SourceConfig view, String way, long runMs, long takenMs, long at) {
                looks.add(view.place + " " + runMs + " " + (at - takenMs));
            }

            @Override
            public void onGrey(SourceConfig view, long gapMs) {
                greys.merge(view.place, 1, Integer::sum);
            }

            @Override
            public void onLost() {
                lost++;
            }

            @Override
            public void onSituation(Situation s, long passedMs) {
                situation = s;
            }
        }, Features.create());
        List<SourceConfig> all = new ArrayList<>();
        for (Place p : views) all.add(config("rec:" + p, p));
        e.sources(all);
        for (SourceConfig c : all) e.state(c.id, SourceState.RUNNING);
        return e;
    }

    /** Test double: a network with a changeable shape that finds one thing. */
    private class Shaped extends Scripted {
        int w = 64;
        int h = 32;
        boolean calm;
        boolean fails;
        float score = 0.9f;
        Detection thing = PostProcessTest.d(PostProcessTest.PERSON, 0, 0.45f, 0.3f, 0.55f, 0.9f);

        @Override
        public void shape(int width, int height) {
            w = width;
            h = height;
        }

        @Override
        public void calm(boolean now) {
            calm = now;
        }

        @Override
        public int inputWidth() {
            return w;
        }

        @Override
        public int inputHeight() {
            return h;
        }

        @Override
        public int detect(byte[] rgb, int width, int height, Detection[] out) throws DetectorException {
            calls++;
            if (fails) throw new DetectorException("test");
            size = width + "x" + height;
            assertEquals(w * h * 3, rgb.length);
            now += takes;
            out[0].set(thing.label, score, thing.left, thing.top, thing.right, thing.bottom);
            return 1;
        }
    }

    /** Test double: a thing with a pattern on quiet ground, at a place that the test chooses. */
    private class Street extends Picture {
        final long taken;
        private final int x;
        private final int top;

        Street(int x) {
            this(x, 60);
        }

        Street(int x, int top) {
            this(x, top, now - 40);
        }

        Street(int x, int top, long taken) {
            super(60);
            this.x = x;
            this.top = top;
            this.taken = taken;
        }

        @Override
        public long takenMs() {
            return taken;
        }

        @Override
        public void grey(byte[] out, int w, int h) {
            for (int i = 0; i < out.length; i++) out[i] = (byte) (90 + (i % w * 7 + i / w * 3) % 5);
            for (int j = top; j < top + 90; j++) {
                for (int i = 0; i < 40; i++) out[j * w + x + i] = (byte) (40 + (i / 7 * 53 + j / 9 * 97) % 160);
            }
        }
    }

    @Test
    public void aViewOfTheRecorderIsMadeStraightAndTheBoxComesBack() {
        Shaped d = new Shaped();
        Engine e = two(Place.FRONT, Place.LEFT);
        assertEquals(WideView.W, e.firstWidth());
        e.detector(PostProcessTest.LABELS, () -> d);
        looker.poll().run();
        assertTrue(e.offer("rec:FRONT", new Street(140)));
        looker.poll().run();
        work();
        assertEquals("480x160", d.size);
        assertEquals("[FRONT 50 90]", looks.toString());
        Scene s = e.scene("rec:FRONT");
        assertEquals(1, s.count);
        // The strip shows only the middle 56 degrees from top to bottom.
        assertTrue(s.boxes[1] > 0.2f && s.boxes[3] < 0.75f);
        assertEquals(0.5f, (s.boxes[0] + s.boxes[2]) / 2, 0.01f);
        assertEquals(now - 50, s.seenMs[0]);
        assertEquals(now - 90, s.placedMs);
        // One ordinary camera more, and all share one input that fits it too.
        List<SourceConfig> more = new ArrayList<>(Arrays.asList(config("rec:FRONT", Place.FRONT), config("cam:9", Place.REAR)));
        e.sources(more);
        now += 2000;
        e.offer("cam:9", new Street(140));
        looker.poll().run();
        e.offer("cam:9", new Street(140));
        looker.poll().run();
        work();
        assertEquals(Engine.PLAIN_W + "x" + Engine.PLAIN_H, d.size);
        assertTrue(faults.toString(), faults.isEmpty());
    }

    @Test
    public void theOwnCarRaisesNothing() {
        Shaped d = new Shaped();
        d.thing = PostProcessTest.d(PostProcessTest.CAR, 0, 0.85f, 0.5f, 1, 1);
        Engine e = two(Place.LEFT);
        e.detector(PostProcessTest.LABELS, () -> d);
        for (int i = 0; i < 20; i++) {
            now += 100;
            e.offer("rec:LEFT", new Street(140));
            while (!looker.isEmpty()) looker.poll().run();
            work();
            assertEquals(0, e.scene("rec:LEFT").count);
        }
        assertTrue(d.calls > 2);
    }

    /** While the detector works, the marks go on with the picture, and its answer comes to where the thing is now. */
    @Test
    public void marksFollowThePictureDuringASlowLook() {
        Shaped d = new Shaped();
        d.takes = 0;
        Engine e = two(Place.FRONT);
        e.detector(PostProcessTest.LABELS, () -> d);
        looker.poll().run();
        // The network sees the thing where it is in the first picture.
        e.offer("rec:FRONT", new Street(140));
        looker.poll().run();
        work();
        float left = e.scene("rec:FRONT").boxes[0];
        now += 1000;
        e.offer("rec:FRONT", new Street(140));
        Runnable slow = looker.poll();
        assertTrue(slow != null);
        work();
        for (int i = 1; i <= 5; i++) {
            now += 100;
            assertTrue("the plain part goes on", e.offer("rec:FRONT", new Street(140 + 6 * i)));
            work();
            assertEquals(left + 6f * i / Sight.GREY_W, e.scene("rec:FRONT").boxes[0], 0.005f);
        }
        slow.run();
        work();
        // The answer is about the old picture.
        assertEquals(left + 20f / Sight.GREY_W, e.scene("rec:FRONT").boxes[0], 11f / Sight.GREY_W);
        assertEquals(1, e.scene("rec:FRONT").count);
    }

    /** The pictures go on during a look, so a known thing must also outlast the time until the answer of the next look is there. */
    @Test
    public void aThingIsNotForgottenJustBeforeTheAnswer() {
        for (int views = 1; views <= 4; views += 3) {
            for (int ms = 100; ms <= 450; ms += 50) {
                int cost = ms;
                Place[] all = views == 1 ? new Place[]{Place.REAR} : new Place[]{Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT};
                Engine e = two(all);
                Shaped d = new Shaped() {
                    @Override
                    public int detect(byte[] rgb, int width, int height, Detection[] out) throws DetectorException {
                        for (long end = now + cost - takes; now < end; now += 47) pictures(e, all);
                        return super.detect(rgb, width, height, out);
                    }
                };
                d.thing = PostProcessTest.d(PostProcessTest.PERSON, 0, 0.47f, 0.45f, 0.5f, 0.6f); // Small, so it takes two looks.
                e.detector(PostProcessTest.LABELS, () -> d);
                looker.poll().run();
                e.reversing(true);
                Scene rear = e.scene("rec:REAR");
                int id = 0;
                for (long start = now; now < start + 20_000; now += 47) {
                    pictures(e, all);
                    if (!looker.isEmpty()) looker.poll().run();
                    work();
                    if (now < start + 8000) continue;
                    String at = views + " views, " + cost + " ms";
                    assertEquals(at, 1, rear.count);
                    if (id == 0) id = rear.ids[0];
                    assertEquals(at + ": the same one all the time", id, rear.ids[0]);
                }
            }
        }
    }

    private int frames;

    private void pictures(Engine e, Place... views) {
        frames++;
        // Not always the same one, or it would count as frozen.
        for (Place p : views) e.offer("rec:" + p, new Street(140 + frames / 7 % 2));
        work();
    }

    /** A car has driven past: the road that is left has another look, so its box does not wait for the next look there. */
    @Test
    public void aBoxDoesNotStayOnTheEmptyRoad() {
        Shaped d = new Shaped();
        Engine e = two(Place.FRONT);
        e.detector(PostProcessTest.LABELS, () -> d);
        looker.poll().run();
        for (int i = 0; i < 8; i++) {
            now += 300;
            e.offer("rec:FRONT", new Street(140));
            while (!looker.isEmpty()) looker.poll().run();
            work();
        }
        assertEquals(1, e.scene("rec:FRONT").count);
        now += 100;
        e.offer("rec:FRONT", new Street(270));
        looker.clear(); // The detector is busy with other views.
        work();
        assertEquals(0, e.scene("rec:FRONT").count);
    }

    /** It has driven past while the detector looked at the picture of before: the answer is right and too late. */
    @Test
    public void aLateAnswerPutsNoBoxOnTheEmptyRoad() {
        for (int x : new int[]{146, 270}) {
            Shaped d = new Shaped();
            d.takes = 0;
            Engine e = two(Place.FRONT);
            e.detector(PostProcessTest.LABELS, () -> d);
            looker.poll().run();
            e.offer("rec:FRONT", new Street(140));
            Runnable slow = looker.poll();
            work();
            now += 100;
            e.offer("rec:FRONT", new Street(x));
            work();
            slow.run();
            work();
            assertEquals(x == 146 ? 1 : 0, e.scene("rec:FRONT").count);
        }
    }

    /** In a queue the vehicles beside the car are often gone when the answer comes. They have no box, but they were there. */
    @Test
    public void aVehicleThatHasGonePastStillCountsForTheOrder() {
        Shaped d = new Shaped();
        d.takes = 0;
        d.thing = PostProcessTest.d(PostProcessTest.CAR, 0, 0.42f, 0.5f, 0.58f, 0.99f);
        Engine e = two(Place.FRONT, Place.REAR);
        e.detector(PostProcessTest.LABELS, () -> d);
        looker.poll().run();
        e.motion(new Motion(10, Motion.Choice.NONE));
        e.offer("rec:FRONT", new Street(140, 60));
        Runnable slow = looker.poll();
        work();
        now += 100;
        e.offer("rec:FRONT", new Street(270, 60));
        work();
        slow.run();
        work();
        assertEquals(0, e.scene("rec:FRONT").count);
        // 27 and 23 % of the looks, and more for the front as long as something was close there a moment ago.
        for (boolean soon : new boolean[]{true, false}) {
            now += soon ? 100 : 2000;
            for (int i = 0; i < 2; i++) {
                now += 50;
                e.offer("rec:FRONT", new Street(270, 60));
                e.offer("rec:REAR", new Street(270, 30));
                while (!looker.isEmpty()) looker.poll().run();
                work();
                d.thing = null;
            }
            double ratio = (double) e.plan.gapMs("rec:FRONT") / e.plan.gapMs("rec:REAR");
            assertEquals(23 / 27.0 / (soon ? 1.43 : 1), ratio, 0.03);
        }
        e.tick();
        work();
        assertEquals(Situation.ALL_ROUND, situation);
    }

    /** Both threads at the same moment: the worker answers and the next look begins before the first one has ended its call. */
    @Test
    public void anAnswerAtOnceDoesNotDisturbTheNextLook() {
        now = 1000;
        Engine[] e = new Engine[1];
        List<String> runs = new ArrayList<>();
        boolean[] again = {true};
        e[0] = new Engine(work -> {
            work.run();
            if (!again[0] || looks.isEmpty()) return;
            again[0] = false;
            now += 700;
            assertTrue(e[0].offer("rec:FRONT", new Street(140)));
        }, looker::add, (ms, work) -> { }, 8, () -> now, () -> -1, new Engine.Listener() {
            @Override
            public void onChange() {
            }

            @Override
            public void onFault(String tag, Throwable t) {
                faults.add(tag);
            }

            @Override
            public void onLook(SourceConfig view, String way, long runMs, long takenMs, long at) {
                looks.add("look");
                runs.add("" + runMs);
            }
        }, Collections.emptyList());
        e[0].sources(Collections.singletonList(config("rec:FRONT", Place.FRONT)));
        e[0].state("rec:FRONT", SourceState.RUNNING);
        Shaped d = new Shaped();
        e[0].detector(PostProcessTest.LABELS, () -> d);
        looker.poll().run();
        e[0].offer("rec:FRONT", new Street(140));
        looker.poll().run();
        assertEquals("its own time", "[50]", runs.toString());
        // The library hangs in the second look, which is watched from its begin.
        assertEquals(1, looker.size());
        for (int i = 0; i < 90; i++) {
            now += 250;
            e[0].tick();
        }
        assertEquals("[detector_hangs]", faults.toString());
    }

    @Test
    public void anOldResultVanishesWithoutNewLooks() {
        Shaped d = new Shaped();
        Engine e = two(Place.FRONT);
        e.detector(PostProcessTest.LABELS, () -> d);
        looker.poll().run();
        e.offer("rec:FRONT", new Street(140));
        looker.poll().run();
        work();
        assertEquals(1, e.scene("rec:FRONT").count);
        for (int i = 0; i < 60; i++) {
            now += 100;
            e.offer("rec:FRONT", new Street(140)); // Pictures come, but the detector never ends its look.
            work();
        }
        assertEquals(0, e.scene("rec:FRONT").count);
    }

    @Test
    public void aLibraryThatHangsIsNotWaitedForEver() {
        Engine e = two(Place.FRONT);
        e.detector(PostProcessTest.LABELS, Shaped::new);
        looker.poll().run();
        e.offer("rec:FRONT", new Street(140));
        work();
        for (int i = 0; i < Engine.HANG_MS / 250; i++) tick(e, 250);
        assertEquals(Engine.State.READY, e.state());
        for (int i = 0; i < 4; i++) tick(e, 250);
        assertEquals(Engine.State.FAILED, e.state());
        assertEquals("[detector_hangs]", faults.toString());
        assertTrue("the plain features go on", e.offer("rec:FRONT", new Street(140)));
    }

    /** Its views are lost together. There is one sign and one sound for that, see Outage, and no warning for one side. */
    @Test
    public void aRecorderThatStopsIsNotToldForOneSide() {
        for (boolean camera : new boolean[]{false, true}) {
            Engine e = two(Place.FRONT, Place.REAR);
            if (camera) {
                e.sources(Arrays.asList(config("rec:FRONT", Place.FRONT), config("cam:9", Place.REAR)));
                e.state("rec:FRONT", SourceState.RUNNING);
                e.state("cam:9", SourceState.RUNNING);
            }
            e.motion(new Motion(60, Motion.Choice.NONE));
            assertTrue("waits for its first picture", e.pictures());
            for (int i = 0; i < 12; i++) {
                for (String id : new String[]{"rec:FRONT", camera ? "cam:9" : "rec:REAR"}) e.offer(id, new Street(140 + i % 7));
                tick(e, 250);
            }
            assertTrue(e.pictures());
            assertEquals(AlertLevel.NONE, e.alert().level);
            for (int i = 0; i < 12; i++) {
                if (camera) e.offer("cam:9", new Street(140 + i % 7));
                // The recorder counts as stopped after three seconds.
                else if (i == 11) e.state("rec:REAR", SourceState.NOT_RECORDING);
                if (i == 11) e.state("rec:FRONT", SourceState.NOT_RECORDING);
                tick(e, 250);
            }
            for (int i = 0; i < 4; i++) {
                if (camera) e.offer("cam:9", new Street(140 + i % 7));
                tick(e, 250);
            }
            assertEquals(camera, e.pictures());
            assertEquals("the other camera still sees", camera ? AlertLevel.WARNING : AlertLevel.NONE, e.alert().level);
            e.close();
        }
    }

    private void tick(Engine e, long after) {
        now += after;
        e.tick();
        work();
    }

    /** The player is parked in the middle of a look, and sleeps for a night. */
    @Test
    public void aSleepingPlayerIsNoHangingLibrary() {
        Engine e = two(Place.FRONT);
        e.detector(PostProcessTest.LABELS, Shaped::new);
        looker.poll().run();
        for (int night = 0; night < 30; night++) {
            tick(e, 250);
            e.offer("rec:FRONT", new Street(140));
            work();
            tick(e, 250);
            tick(e, 9 * 3_600_000L);
            looker.poll().run();
            work();
            assertEquals(Engine.State.READY, e.state());
        }
        assertEquals("[]", faults.toString());
    }

    @Test
    public void waysAreOnlyTriedInACalmMoment() {
        Shaped d = new Shaped();
        Engine e = two(Place.FRONT);
        e.detector(PostProcessTest.LABELS, () -> d);
        looker.poll().run();
        for (boolean[] c : new boolean[][]{{false, false}, {true, false}, {true, true}}) {
            now += c[0] ? Engine.CALM_MS : 2000;
            e.reversing(c[1]);
            e.offer("rec:FRONT", new Street(140));
            looker.poll().run();
            work();
            assertEquals(c[0] && !c[1], d.calm);
        }
    }

    /** Both want the same pictures; the lines come second but must not lose their turn each time. */
    @Test
    public void theLinesAreLookedAtFiveTimesASecond() {
        int[] looks = {0};
        Engine e = new Engine(worker::add, () -> now, new Engine.Listener() {
            @Override
            public void onChange() {
            }

            @Override
            public void onFault(String tag, Throwable t) {
                faults.add(tag);
            }

            @Override
            public void onRoad(long runMs) {
                looks[0]++;
            }
        }, Features.create());
        SourceConfig front = SourceConfig.recorder(com.hadesvault.radar.core.source.Place.FRONT);
        front.checked = true;
        e.sources(Collections.singletonList(front));
        e.state(front.id, SourceState.RUNNING);
        e.motion(new Motion(80, Motion.Choice.NONE));
        com.hadesvault.radar.core.road.DrawnRoad road = new com.hadesvault.radar.core.road.DrawnRoad(22);
        now = 1000;
        for (int i = 0; i < 200; i++) {
            if (i == 100) looks[0] = 0;
            now += 99;
            // Another noise each time, or the picture would count as frozen.
            e.offer(front.id, road.clear().noise(6, i).taken(now));
            now += 1;
            work();
        }
        assertTrue(faults.toString(), faults.isEmpty());
        assertTrue("" + looks[0], looks[0] >= 40 && looks[0] <= 51);
    }

    /** From the answer of the detector to a place in metres, and only for cameras that were measured. */
    @Test
    public void theAnswersGiveAPlaceInMetres() {
        EngineRig rig = new EngineRig(() -> now, looker::add, (ms, r) -> { });
        looker.poll().run();
        assertNotNull(rig.around());
        rig.state(SourceState.RUNNING);
        now = 1000;
        AroundThing[] out = {new AroundThing(), new AroundThing(), new AroundThing()};
        for (int i = 0; i < 4; i++) {
            now += 300;
            rig.picture(Place.FRONT, new Street(140 + i));
            while (!looker.isEmpty()) looker.poll().run();
        }
        assertEquals("[]", rig.faults.toString());
        assertEquals(1, rig.around().read(now, out));
        assertEquals(Kind.PERSON, out[0].kind);
        assertTrue("ahead: " + out[0].y, out[0].y > 2);
        Scene front = rig.scene(Place.FRONT);
        assertEquals(1, front.count);
        assertTrue("the mark in the picture is the same person", out[0].marked(Place.FRONT, front.ids[0]));
        rig.state(SourceState.LOST);
        assertEquals("without pictures nothing is known", 0, rig.around().read(now, out));
    }

    /** For the ring around the car: how long ago Radar looked is the end of the last answer, and nothing else makes it younger. */
    @Test
    public void theAgeOfAViewIsThatOfItsLastAnswer() {
        EngineRig rig = new EngineRig(() -> now, looker::add, (ms, r) -> { });
        looker.poll().run();
        rig.state(SourceState.RUNNING);
        now = 1000;
        rig.picture(Place.FRONT, new Street(140));
        assertEquals("the look has only begun", 0, rig.answeredMs(Place.FRONT));
        now = 1250;
        while (!looker.isEmpty()) looker.poll().run();
        assertEquals(1250, rig.answeredMs(Place.FRONT));
        assertEquals("another view", 0, rig.answeredMs(Place.REAR));
        now = 1600;
        rig.picture(Place.FRONT, new Street(141));
        rig.tick(false);
        assertEquals("a new picture is no answer", 1250, rig.answeredMs(Place.FRONT));
        rig.state(SourceState.LOST);
        assertEquals("nothing is known any more", 0, rig.answeredMs(Place.FRONT));
    }

    /** The same recorder is in cars whose cameras sit at other places, so the owner must have said that it is this car. */
    @Test
    public void anotherCarGetsNoPlaceInMetres() {
        EngineRig rig = new EngineRig(() -> now, looker::add, (ms, r) -> { });
        rig.metres(false);
        looker.poll().run();
        assertNull(rig.around());
        rig.state(SourceState.RUNNING);
        now = 1000;
        for (int i = 0; i < 8; i++) {
            if (i == 4) rig.metres(true);
            now += 300;
            rig.picture(Place.FRONT, new Street(140 + i));
            while (!looker.isEmpty()) looker.poll().run();
            assertEquals("found in the picture all the same", 1, rig.scene(Place.FRONT).count);
            assertEquals(i >= 4, rig.around() != null);
        }
        assertEquals(1, rig.things(false));
        rig.metres(false);
        assertNull(rig.around());
        rig.metres(true);
        assertEquals("begins anew", 0, rig.things(false));
        assertEquals("[]", rig.faults.toString());
    }

    @Test
    public void otherCamerasGiveNoPlaceInMetres() {
        Engine e = two(Place.FRONT);
        e.metres(true);
        SourceConfig c = new SourceConfig("cam:1");
        c.place = Place.FRONT;
        e.sources(Collections.singletonList(c));
        assertNull(e.around());
    }

    /** The thread of a grey picture is that of all of Radar: a fault there may cost this picture, but not the process. */
    @Test
    public void aFaultWithAGreyPictureEndsNothing() {
        EngineRig rig = new EngineRig(() -> now, looker::add, (ms, r) -> { });
        rig.state(SourceState.RUNNING);
        now = 1000;
        rig.stepping = () -> {
            throw new IllegalStateException("made up");
        };
        rig.picture(Place.FRONT, new Street(140));
        assertEquals("[step java.lang.IllegalStateException: made up]", rig.faults.toString());
        rig.stepping = () -> { };
        for (int i = 0; i < 8; i++) {
            now += 100;
            rig.picture(SourceConfig.RECORDER_PLACES[i % 4], new Street(140 + i));
        }
        assertFalse("the next pictures are worked on", rig.greys.get(Place.REAR).isEmpty());
        assertEquals(1, rig.faults.size());
    }
}
