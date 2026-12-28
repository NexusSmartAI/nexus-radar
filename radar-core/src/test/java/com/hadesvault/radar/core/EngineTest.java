/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Detector;
import com.hadesvault.radar.core.detect.DetectorException;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.PostProcessTest;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.feature.Feature;
import com.hadesvault.radar.core.feature.FeatureId;
import com.hadesvault.radar.core.feature.Features;
import com.hadesvault.radar.core.feature.Hints;
import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.feature.Sight;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.RawFrame;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.core.source.SourceState;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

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
            assertEquals("no alert before the third picture", 0, engine.scene(ID).count);
            now += 100;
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
    public void dropsPicturesWhileBusyOrResting() {
        Scripted d = new Scripted();
        engine.detector(PostProcessTest.LABELS, () -> d);
        work();
        assertTrue(frame(1));
        assertFalse("busy", frame(2));
        work();
        assertFalse("resting", frame(3));
        now += 500;
        assertTrue(frame(4));
        work();
        assertEquals(4, d.first);
        assertEquals(2, d.calls);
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
        // About 60 % of the time, so about every 1.5 seconds.
        assertTrue(d.calls + "", d.calls >= 17 && d.calls <= 22);
        assertTrue(dark.log.size() + "", dark.log.size() > 3 * d.calls);
        assertFalse(stopped);
    }

    /** A detector that always finds one still person. While it works, all cameras go on giving pictures. */
    private Engine shared(int cameras, long[] cost) {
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
            work();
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
                // Working takes 60 % of the time, the rest is at most 1.5 s, and a camera waits for its next picture.
                long round = cameras * (takes + Math.min(1500, takes * 2 / 3));
                if (round < Engine.USEFUL_MS * 0.75) assertEquals(at + "running", 1, r[0], 0);
                if (round > Engine.USEFUL_MS) assertEquals(at + "running", 0, r[0], 0);
            }
        }
        assertTrue(faults.toString(), faults.isEmpty());
    }

    @Test
    public void detectionIsRunningAgainWhenItGetsFaster() {
        long[] takes = {600};
        Engine e = shared(4, takes);
        watchAny(e, 4, 20_000);
        assertEquals(StallWatch.State.TOO_SLOW, e.flow("cam:0"));
        takes[0] = 60;
        watchAny(e, 4, 20_000);
        assertEquals(1, watch(e, 4, 5000)[0], 0);
    }

    private void watchAny(Engine e, int cameras, long ms) {
        for (long end = now + ms; now < end; now += 33) {
            offerAll(e, cameras);
            work();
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
}
