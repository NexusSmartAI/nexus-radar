/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import com.hadesvault.radar.core.around.Around;
import com.hadesvault.radar.core.around.AroundThing;
import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Detector;
import com.hadesvault.radar.core.detect.PostProcessTest;
import com.hadesvault.radar.core.feature.Alert;
import com.hadesvault.radar.core.feature.Features;
import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.RawFrame;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.core.source.SourceState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.LongSupplier;

/** The real engine with the four views of the recorder and a detector that sees one person, not near, in each, for tests of other packages. */
public final class EngineRig {
    public final List<String> faults = new ArrayList<>();
    /** Times of the answers of each view. */
    public final Map<Place, List<Long>> looks = new EnumMap<>(Place.class);
    /** Times when the marks of each view went on with a new grey picture. */
    public final Map<Place, List<Long>> greys = new EnumMap<>(Place.class);
    /** The last time at which a view did not count as watched, and why. */
    public long unwatchedAt;
    public String unwatched = "";
    /** How long each view did not count as watched, in ms. */
    public final Map<Place, Long> unwatchedMs = new EnumMap<>(Place.class);
    /** From the picture of a look to its answer. */
    public long worstLookAge;
    /** The same for each look, and to the begin of its run. */
    public final List<Long> ages = new ArrayList<>();
    public final List<Long> agesBefore = new ArrayList<>();
    /** What lets the time of a run, of an answer and of a grey picture pass, on their threads. */
    public Runnable running = () -> { };
    public Runnable answering = () -> { };
    public Runnable stepping = () -> { };
    /** What all threads have worked; below 0: not known. */
    public LongSupplier cpu = () -> -1;
    /** Begins of the runs that have no answer yet. */
    private final ArrayDeque<Long> begins = new ArrayDeque<>();
    private final LongSupplier clock;
    private final List<SourceConfig> views = new ArrayList<>();
    private final Engine engine;

    /** Every person is near from now on. */
    public volatile boolean near;

    /** @param looker the thread of the detector; the test decides how long a look takes */
    public EngineRig(LongSupplier clock, Executor looker, BiConsumer<Long, Runnable> alarm) {
        this(clock, Runnable::run, looker, alarm);
    }

    public EngineRig(LongSupplier clock, Executor worker, Executor looker, BiConsumer<Long, Runnable> alarm) {
        this.clock = clock;
        engine = new Engine(worker, looker, alarm::accept, 8, clock, () -> cpu.getAsLong(), new Engine.Listener() {
            @Override
            public void onChange() {
            }

            @Override
            public void onFault(String tag, Throwable t) {
                faults.add(tag + (t == null ? "" : " " + t));
            }

            @Override
            public void onLook(SourceConfig view, String way, long runMs, long takenMs, long now) {
                looks.get(view.place).add(now);
                worstLookAge = Math.max(worstLookAge, now - takenMs);
                ages.add(now - takenMs);
                agesBefore.add(begins.poll() - takenMs);
                answering.run();
            }

            @Override
            public void onWatched(SourceConfig view, boolean watched, long passedMs) {
                if (watched) return;
                unwatchedAt = clock.getAsLong();
                unwatchedMs.merge(view.place, passedMs, Long::sum);
                unwatched = view.place + " " + engine.flow(view.id) + ", " + passedMs + " ms";
            }

            @Override
            public void onGrey(SourceConfig view, long gapMs) {
                greys.get(view.place).add(clock.getAsLong());
                stepping.run();
            }
        }, Features.create());
        for (Place p : SourceConfig.RECORDER_PLACES) {
            looks.put(p, Collections.synchronizedList(new ArrayList<>()));
            greys.put(p, Collections.synchronizedList(new ArrayList<>()));
            SourceConfig c = SourceConfig.recorder(p);
            c.checked = true;
            views.add(c);
        }
        engine.metres(true);
        engine.sources(views);
        engine.detector(PostProcessTest.LABELS, Person::new);
    }

    private final class Person implements Detector {
        private int width = 480, height = 160;

        @Override
        public void shape(int width, int height) {
            this.width = width;
            this.height = height;
        }

        @Override
        public int inputWidth() {
            return width;
        }

        @Override
        public int inputHeight() {
            return height;
        }

        @Override
        public int detect(byte[] rgb, int width, int height, Detection[] out) {
            begins.add(clock.getAsLong());
            running.run();
            if (near) out[0].set(PostProcessTest.PERSON, 0.9f, 0.4f, 0.2f, 0.6f, 0.9f);
            else out[0].set(PostProcessTest.PERSON, 0.9f, 0.47f, 0.45f, 0.5f, 0.6f);
            return 1;
        }

        @Override
        public void close() {
        }
    }

    public void state(SourceState now) {
        for (SourceConfig c : views) engine.state(c.id, now);
    }

    public void picture(Place place, RawFrame frame) {
        for (SourceConfig c : views) if (c.place == place) engine.offer(c.id, frame);
    }

    public void again(Place place, RawFrame frame) {
        for (SourceConfig c : views) if (c.place == place) engine.again(c.id, frame);
    }

    public boolean wants(Place place, long takenMs) {
        for (SourceConfig c : views) if (c.place == place) return engine.wants(c.id, takenMs);
        return false;
    }

    public void motion(Motion now) {
        engine.motion(now);
    }

    public void gps(float kmh) {
        engine.gps(kmh, Float.NaN, clock.getAsLong());
    }

    /** How many things there are around the car now. @param behind only those behind its middle */
    public int things(boolean behind) {
        Around around = engine.around();
        if (around == null) return 0;
        AroundThing[] all = new AroundThing[Around.MAX];
        for (int i = 0; i < all.length; i++) all[i] = new AroundThing();
        int n = around.read(clock.getAsLong(), all);
        int found = 0;
        for (int i = 0; i < n; i++) if (!behind || all[i].y < 0) found++;
        return found;
    }

    /** @param on the owner says that this is the car whose cameras were measured */
    void metres(boolean on) {
        engine.metres(on);
    }

    Around around() {
        return engine.around();
    }

    Scene scene(Place place) {
        for (SourceConfig c : views) if (c.place == place) return engine.scene(c.id);
        return null;
    }

    long answeredMs(Place place) {
        for (SourceConfig c : views) if (c.place == place) return engine.answeredMs(c.id);
        return 0;
    }

    public Alert alert() {
        return engine.alert();
    }

    public void tick(boolean reversing) {
        engine.reversing(reversing);
        engine.tick();
    }

    /** As the surfaces ask it. @return how many views are shown as live now */
    public int live() {
        int n = 0;
        for (SourceConfig c : views) {
            if (new SourceView(c, engine.sourceState(c.id), engine.flow(c.id), Banner.WATCHING, engine.scene(c.id)).live()) n++;
        }
        return n;
    }

    /** Views with a person in them now. */
    public int found() {
        int n = 0;
        for (SourceConfig c : views) if (engine.scene(c.id).count > 0) n++;
        return n;
    }

    public boolean ready() {
        return engine.state() == Engine.State.READY;
    }

    public int looks(Place p, long from, long to) {
        int n = 0;
        for (long t : looks.get(p)) if (t >= from && t < to) n++;
        return n;
    }
}
