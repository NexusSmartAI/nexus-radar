/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import com.hadesvault.radar.core.around.Around;
import com.hadesvault.radar.core.around.CarCameras;
import com.hadesvault.radar.core.around.OwnStill;
import com.hadesvault.radar.core.around.Traffic;
import com.hadesvault.radar.core.car.Attention;
import com.hadesvault.radar.core.car.Situation;
import com.hadesvault.radar.core.car.SituationWatch;
import com.hadesvault.radar.core.detect.BoxMover;
import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Detector;
import com.hadesvault.radar.core.detect.DetectorException;
import com.hadesvault.radar.core.detect.DirectMap;
import com.hadesvault.radar.core.detect.InTheWay;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.LabelMap;
import com.hadesvault.radar.core.detect.LookPlan;
import com.hadesvault.radar.core.detect.PostProcess;
import com.hadesvault.radar.core.detect.SpeedMeter;
import com.hadesvault.radar.core.detect.Track;
import com.hadesvault.radar.core.detect.Tracker;
import com.hadesvault.radar.core.detect.WideView;
import com.hadesvault.radar.core.feature.Alert;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.feature.Arbiter;
import com.hadesvault.radar.core.feature.Feature;
import com.hadesvault.radar.core.feature.FeatureGate;
import com.hadesvault.radar.core.feature.FeatureId;
import com.hadesvault.radar.core.feature.FrozenWatch;
import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.feature.Reason;
import com.hadesvault.radar.core.feature.Sight;
import com.hadesvault.radar.core.feature.Stir;
import com.hadesvault.radar.core.feature.Thresholds;
import com.hadesvault.radar.core.road.RoadMarks;
import com.hadesvault.radar.core.road.RoadWatch;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.RawFrame;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.core.source.SourceState;
import com.hadesvault.radar.core.source.Turns;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

/**
 * From the pictures of all sources to one alert. Pictures come from the source threads. One worker thread keeps the followed
 * objects, the features and the alerts; it also moves the objects with the picture. The detector has a second thread, so that
 * a slow look holds up nothing else. While the worker is busy new pictures are dropped for it, so it always continues with the
 * newest one, see {@link Turns}. For the detector one picture waits ready while it works: that of the view that {@link LookPlan}
 * has chosen as the next one, see {@link LookStore}. So the detector goes on at once.
 */
public final class Engine {
    static final int MAX_RAW = PostProcess.MAX_RAW;
    static final int MAX_SIDE = 1024;
    private static final int MAX_FAILURES = 3;
    /** Input of the network for pictures of the usual shape. */
    static final int PLAIN_W = 480, PLAIN_H = 256;
    /** In a straight picture the detector is much surer about what is there, and makes fewer mistakes. Measured, see MODEL_CARD.md. */
    private static final float STRAIGHT_BONUS = 0.1f;
    /** A known object needs so much less to be still there. */
    private static final float KNOWN_BONUS = 0.15f;
    private static final float LEAST_SCORE = 0.25f;
    /** After so long the library hangs; the plain features go on without it. Counted only while the player is awake. */
    static final long HANG_MS = 20_000;
    /** The ways of the detector are not tried in the first minutes, when the player has enough to do: once the wrong one was chosen then. */
    static final long CALM_MS = 5 * 60_000;
    /** Between two ticks. A longer time means that the player has slept or was held up, and not only the library. */
    private static final long TICK_MOST_MS = 1000;
    /** Whatever the plan says, nothing is kept longer without a new look. */
    static final long MAX_RESULT_MS = 5000;
    /** Nobody looks at a picture that has waited so long, for example because the source has stopped. */
    private static final long STALE_MS = 1000;
    /**
     * The next picture is made ready so long before the detector is free, and the time that this takes: earlier it would be old
     * when its look begins, and to make another one ready is work for nothing.
     */
    private static final long SPARE_MS = 30;
    /** Cameras can give so few pictures that the detector would miss the right one by waiting for it. */
    private static final long MOST_APART_MS = 300;
    /**
     * A detector that has worked is opened again so long after it failed. Not for ever: what fails each time would only cost the
     * player time. One that never worked is not tried again at all.
     */
    static final long[] REOPEN_MS = {10_000, 30_000, 120_000, 600_000};
    /** After it has worked for so long again, the tries begin anew. */
    private static final long GOOD_MS = 10 * 60_000;
    /** So long a thing stays at least without a new look. What cannot be followed goes at once, so this leaves few marks at a wrong place. */
    private static final long KEEP_MS = 1200;
    /** From this size on a thing that gets bigger quickly counts as coming, and a vehicle as close beside the car. Shares of the picture. */
    private static final float COMING_SIZE = 0.12f, BESIDE_SIZE = 0.2f;
    /** So many times as long as an answer is of use: then the view does not only wait, something is broken. */
    private static final int BROKEN = 3;
    /** The time between two looks is not always the same. */
    private static final long ANSWER_MS = 150;
    /** The same before the pace is known. */
    private static final long FIRST_KEEP_MS = 1500;
    /** An answer about an older picture says nothing about now: the look was very slow, or the player has slept meanwhile. */
    static final long ANSWER_MOST_MS = 3000;
    /** Nor does a picture that comes so late. The loop of the recorder hands over none above 1 s; reading four views takes some time too. */
    static final long OLD_MS = 1500;

    /** SWITCHED_OFF: the library ended the app the last time, see ModelGuard. */
    public enum State { LOADING, READY, FAILED, SWITCHED_OFF }

    interface Opener {
        Detector open() throws DetectorException;
    }

    interface Listener {
        /** A new scene, alert or state. Worker thread. */
        void onChange();

        /** Worker or source thread. */
        void onFault(String tag, Throwable t);

        /**
         * For the numbers of the performance, after each look. Worker thread.
         *
         * @param takenMs time of the picture, 0 when not known
         */
        default void onLook(SourceConfig view, String way, long runMs, long takenMs, long now) {
        }

        /**
         * Where the time of this look went, right after {@link #onLook}. Worker thread.
         *
         * @param ageMs   how old the picture was when the detector began, -1 when not known
         * @param waitMs  from the picture to the begin of the run
         * @param idleMs  so long the detector had nothing to do or rested before the run, -1 at the first
         * @param afterMs from the end of the run to the answer
         * @param gapMs   since the answer before for this view, 0 at the first
         */
        default void onTimes(SourceConfig view, long ageMs, long waitMs, long idleMs, long afterMs, long gapMs) {
        }

        /** A look has ended without an answer that could be used. Any thread. */
        default void onLost() {
        }

        /** Four times a second for each view: whether the detection has really watched it. Worker thread. */
        default void onWatched(SourceConfig view, boolean watched, long passedMs) {
        }

        /** Four times a second: what decides about the order of the looks. Worker thread. */
        default void onSituation(Situation now, long passedMs) {
        }

        /**
         * Four times a second: who says now that the own car stands. Worker thread.
         *
         * @param pictures see {@link OwnStill}
         * @param gps      the speed that is known
         */
        default void onStands(boolean pictures, boolean gps, long passedMs) {
        }

        /** What is followed now, after each look. Worker thread, and only during the call. @param placedMs time of the picture that the places belong to */
        default void onTracks(SourceConfig view, Tracker things, LabelMap labels, long placedMs, long now) {
        }

        /** The marks of this view go on with a new grey picture. Worker thread. @param gapMs since the one before, 0 at the first */
        default void onGrey(SourceConfig view, long gapMs) {
        }

        /** One look for the lines of the lane is over. Worker thread. */
        default void onRoad(long runMs) {
        }
    }

    /** Runs something later on the thread of the detector. */
    interface Alarm {
        void in(long ms, Runnable work);
    }

    /** The input of the network. Does not change; another one takes its place. */
    private static final class Shape {
        final int width;
        final int height;
        final boolean keeps;
        /** What was asked for: only straight strips are looked at. */
        final boolean strips;
        /** The input is big enough for a strip. */
        final boolean straight;

        Shape(int width, int height, boolean keeps, boolean strips) {
            this.width = width;
            this.height = height;
            this.keeps = keeps;
            this.strips = strips;
            straight = width >= WideView.W && height >= WideView.H;
        }
    }

    /** One picture for the detector and everything that belongs to it, from the source to its answer. Who owns it: see {@link LookStore}. */
    private final class Shot extends LookStore.Item {
        final Runnable answer = () -> answer(this);
        final byte[] grey = new byte[Sight.GREY_W * Sight.GREY_H];
        final Detection[] raw = Detection.array(MAX_RAW);
        byte[] rgb;
        /** The wide picture before it is made straight; null as long as no view needs it. */
        byte[] wide;
        Shape shape;
        Slot slot;
        /** The picture was made straight; null when not. */
        WideView view;
        /** The size of the picture in the input. */
        int width;
        int height;
        boolean hasGrey;
        /** When it was taken, 0 when not known, and when it came. */
        long taken;
        long came;
        long beganMs;
        long idleMs;
        long endedMs;
        long runMs;
        int count;

        void fill(Slot s, RawFrame frame, Shape to, boolean withGrey, long now) {
            shape = to;
            slot = s;
            if (rgb == null || rgb.length != to.width * to.height * 3) rgb = new byte[to.width * to.height * 3];
            view = to.straight ? s.wide : null;
            if (view != null) {
                if (!direct(s.direct, frame)) {
                    if (wide == null) wide = new byte[WideView.FROM_W * WideView.FROM_H * 3];
                    frame.rgb(wide, WideView.FROM_W, WideView.FROM_H);
                    view.fill(wide, rgb);
                }
                fit(WideView.W, WideView.H);
            } else {
                fit(frame.width(), frame.height());
                frame.rgb(rgb, width, height);
            }
            hasGrey = withGrey;
            if (withGrey) frame.grey(grey, Sight.GREY_W, Sight.GREY_H);
            taken = frame.takenMs();
            came = now;
        }

        /** The short way to the strip. What goes wrong there costs only this way, never the picture. */
        private boolean direct(DirectMap map, RawFrame frame) {
            try {
                return map.fill(frame, rgb);
            } catch (RuntimeException e) {
                map.failed();
                listener.onFault("direct", e);
                return false;
            }
        }

        /** See {@link Detector#keepsShape()}. */
        private void fit(int w, int h) {
            width = shape.width;
            height = shape.height;
            if (!shape.keeps || w < 1 || h < 1) return;
            float scale = Math.min((float) width / w, (float) height / h);
            width = Math.max(1, Math.min(width, Math.round(w * scale)));
            height = Math.max(1, Math.min(height, Math.round(h * scale)));
        }
    }

    /** One grey picture for the worker. Who owns it: see {@link GreyStore}. */
    private final class Plain {
        final byte[] grey = new byte[Sight.GREY_W * Sight.GREY_H];
        final Runnable step = () -> step(this);
        Slot slot;
        /** When it was taken, 0 when not known, when it came, and how long reading it took. */
        long taken;
        long came;
        long readMs;
    }

    /** Everything about one source. */
    private static final class Slot {
        final SourceConfig config;
        final StallWatch watch = new StallWatch();
        final FrozenWatch frozen = new FrozenWatch();
        final Scene scene = new Scene();
        volatile SourceState state = SourceState.OPENING;
        volatile boolean gone;
        final AnswerWatch answers = new AnswerWatch();
        /** Left out by plan, see {@link LookPlan#seldom}. Written by the worker. */
        volatile boolean seldom;
        /** Time of the picture of the last look, 0 when not known: the detector never looks twice at the same one. */
        volatile long lookedTaken;
        /** The same for the last grey picture. */
        volatile long greyedTaken;
        /** The same for the newest one that was here. */
        volatile long cameTaken;
        /** When the last picture came, and the usual time between two. */
        volatile long cameMs;
        volatile float apartMs;
        // Worker only.
        final Tracker tracker = new Tracker();
        /** Of the last look. */
        long lookRunMs;
        long keepMs = Tracker.KEEP_MS;
        long answeredMs;
        /** A copy of it for every thread, set when the marks of that answer can be read. 0 when nothing is known of this view now. */
        volatile long toldMs;
        /** Null for a camera whose picture goes to the detector as it is. */
        final WideView wide;
        /** The short way to the same strip; null when there is none. */
        final DirectMap direct;
        /** Null for all but the front view of the recorder. */
        final RoadWatch road;
        /** One look for the lines; always the same object, so that none is made for a picture. */
        Runnable roadLook;
        final Stir stir = new Stir();
        /** The newest grey picture of this source, that the places of the objects belong to, and when it was taken, as well as that is known. */
        byte[] grey;
        long greyTaken;
        /** When the marks went on with a picture the last time. */
        long steppedMs;
        /** Features that may look now; the others start fresh when they may again. */
        final Set<FeatureId> looking = EnumSet.noneOf(FeatureId.class);

        Slot(SourceConfig config, LongSupplier clock) {
            this.config = config;
            wide = WideView.of(config);
            direct = wide == null ? null : new DirectMap(wide);
            road = RoadWatch.of(config, clock);
        }
    }

    private final Executor worker;
    private final Executor looker;
    private final LongSupplier cpu;
    private final LongSupplier clock;
    private final Listener listener;
    private final List<Feature> features;
    /** The grey picture is needed. */
    private volatile boolean plain;
    private final Turns turns = new Turns();
    final LookPlan plan;
    /** Decides on a slow player how many views are looked at, see {@link #mayLeaveOut}. */
    private final SpeedMeter speed;
    private final SituationWatch situations = new SituationWatch();
    private final LookStore<Shot> store = new LookStore<>(Shot::new);
    private final Alarm alarm;
    private final AtomicBoolean alarmed = new AtomicBoolean();
    private final GreyStore<Plain> greys = new GreyStore<>(Plain::new);
    private final AtomicBoolean ticking = new AtomicBoolean();
    private final Runnable look = this::look;
    private final Runnable wake = this::wake;
    private final Runnable reshape = this::reshape;
    private final Runnable tick = this::onTick;
    private final Runnable reopen = this::reopen;

    private volatile Slot[] slots = {};
    private volatile boolean metres;
    /**
     * Everything around the car in metres. Only views of the first player are put into it, and only when the owner has said that
     * this is the measured car, see {@link #metres}: the same recorder is in cars whose cameras sit at other places.
     */
    private final Around around = new Around(CarCameras.first(), Traffic.UNKNOWN);
    /** Null without a detector. */
    private volatile State state;
    private volatile LabelMap labels;
    private volatile Opener opener;
    /** The detector has given an answer. */
    private volatile boolean worked;
    private volatile long failedMs;
    private volatile boolean closed;
    private volatile Motion motion = Motion.UNKNOWN;
    private volatile float minScore = 0.5f;
    private volatile Set<FeatureId> on = EnumSet.allOf(FeatureId.class);
    private volatile Set<FeatureId> broken = EnumSet.noneOf(FeatureId.class);
    private volatile Alert alert = Alert.NONE;
    private final Object toneLock = new Object();
    private AlertLevel tone = AlertLevel.NONE;

    /** Null before the network is open. */
    private volatile Shape shape;
    /** The picture of the present look; belongs to the one who has the detector, see LookStore. */
    private Shot running;
    /** Start of the present look, 0 between two looks. */
    private volatile long lookStartMs;
    /** What it usually takes to make a picture ready. Only the thread that fills writes it. */
    private volatile float fillMs;
    private volatile long readyMs;
    private volatile boolean reversing;
    private volatile Attention attention = Attention.NONE;
    private volatile String watched;
    private volatile boolean strained;

    /** Thread of the detector only. */
    private Detector detector;
    private int failures;
    /** End of the last look, 0 before the first. */
    private long idleSince;
    /** What all threads had worked at the end of the last look, -1 when not known. */
    private long cpuMs = -1;
    private volatile String way = "";

    // Worker only.
    /** So often it was opened again. */
    private int reopened;
    private long tickedMs;
    /** Start of the look that the time belongs to. */
    private long hungLook;
    private long hungMs;
    /** See {@link Sight#blind}, at the last tick. */
    private boolean blind;
    private final int[] featureFailures = new int[FeatureId.values().length];
    private final PostProcess post = new PostProcess();
    private final BoxMover mover = new BoxMover(Sight.GREY_W, Sight.GREY_H);
    private final Arbiter arbiter = new Arbiter();
    private final Sight sight = new Sight();
    private final RoadMarks road = new RoadMarks();
    private final OwnStill ownStill = new OwnStill(Place.values().length);
    /** When its pictures said the last time that the own car stands, 0 when they do not say it. */
    private long stillMs;

    /** For the tests: one thread for all, and nothing known about the processor. */
    Engine(Executor worker, LongSupplier clock, Listener listener, List<Feature> features) {
        this(worker, worker, (ms, work) -> { }, 4, clock, () -> -1, listener, features);
    }

    /**
     * @param looker   one thread for the detector
     * @param alarm    ends a rest of the detector, on the same thread; without one the next picture or tick does it
     * @param cpu      time that all threads of the app have worked, in ms, or -1
     * @param features new objects for this engine only
     */
    Engine(Executor worker, Executor looker, Alarm alarm, int cores, LongSupplier clock, LongSupplier cpu, Listener listener,
            List<Feature> features) {
        this.worker = worker;
        this.looker = looker;
        this.alarm = alarm;
        this.cpu = cpu;
        plan = new LookPlan(cores);
        speed = new SpeedMeter(cores, LookPlan.SHARE, null);
        this.clock = clock;
        this.listener = listener;
        this.features = new ArrayList<>(features);
        boolean any = false;
        for (Feature f : features) any |= !f.id().model && !f.onTick();
        plain = any;
    }

    /** Looks for frozen pictures also without any plain feature, for example in the set-up. */
    void watchPictures() {
        plain = true;
    }

    /** At most once. Without this call only the plain features work. */
    void detector(LabelMap labels, Opener opener) {
        state = State.LOADING;
        this.opener = opener;
        looker.execute(() -> load(labels));
    }

    /** Instead of {@link #detector}: detection stays off until the user wants to try it again. */
    void switchedOff() {
        state = State.SWITCHED_OFF;
    }

    State state() {
        return state;
    }

    private boolean detects() {
        return state != null && state != State.SWITCHED_OFF;
    }

    Alert alert() {
        return alert;
    }

    /** The strongest tone since the last call. */
    AlertLevel takeTone() {
        synchronized (toneLock) {
            AlertLevel t = tone;
            tone = AlertLevel.NONE;
            return t;
        }
    }

    Set<FeatureId> broken() {
        return broken;
    }

    void motion(Motion m) {
        motion = m;
        moved();
    }

    /** What the car itself says. */
    void reversing(boolean now) {
        if (reversing == now) return;
        reversing = now;
        moved();
    }

    /** One answer of GPS, each one. Its speed comes in {@link #motion} too, but only when it has changed. @param kmh NaN when not known. @param takenMs when it was measured */
    void gps(float kmh, float bearing, long takenMs) {
        around.gps(kmh, backwards(), bearing, takenMs, clock.getAsLong());
    }

    /** Main thread. @param on this is the car whose cameras were measured */
    void metres(boolean on) {
        if (metres == on) return;
        metres = on;
        for (Slot s : slots) {
            if (!s.config.measured()) continue;
            around.clear(s.config.place);
            around.view(s.config.place, on ? s.wide : null, s.config.mirror);
        }
        listener.onChange();
    }

    private boolean inMetres(Slot s) {
        return metres && s.config.measured();
    }

    void traffic(Traffic side) {
        around.traffic(side);
    }

    /** Null as long as no view gives places in metres. Any thread. */
    Around around() {
        return around.sees() ? around : null;
    }

    private boolean backwards() {
        return reversing || motion.choice == Motion.Choice.REVERSING;
    }

    private void moved() {
        long now = clock.getAsLong();
        situations.motion(motion, backwards(), now);
        situation(now);
    }

    /** Also from time to time, because some situations begin or end only by the time that has passed. */
    private Situation situation(long now) {
        Situation s = situations.now(now);
        Motion m = motion;
        plan.situation(s, m.known() && !m.moving(), situations.movesOff(now));
        return s;
    }

    /** Which views matter most now. Only the order of the looks changes. */
    void attention(Attention now) {
        attention = now;
        plan.attention(now);
    }

    /** @param id the view that stands large on the live page, or null */
    void watched(String id) {
        watched = id;
        plan.watched(id);
        turns.watched(id);
    }

    /** The player is hot or short of memory, so its speed says nothing now. */
    void strained(boolean now) {
        strained = now;
    }

    void tune(float minScore, Set<FeatureId> on) {
        this.minScore = minScore;
        this.on = on;
    }

    // --- Sources. Main thread.

    /** Unchanged sources keep their memory; changed ones start again. */
    void sources(List<SourceConfig> wanted) {
        Slot[] old = slots;
        Slot[] all = new Slot[wanted.size()];
        List<Slot> gone = new ArrayList<>();
        Set<Slot> kept = new HashSet<>();
        List<Slot> added = new ArrayList<>();
        for (int i = 0; i < all.length; i++) {
            SourceConfig c = wanted.get(i);
            Slot before = find(old, c.id);
            if (before != null && before.config.same(c)) {
                all[i] = before;
                kept.add(before);
                continue;
            }
            Slot fresh = all[i] = new Slot(c.copy(), clock);
            added.add(fresh);
            fresh.roadLook = () -> roadLook(fresh);
            if (before != null) {
                all[i].state = before.state;
                // The source itself goes on; only what was learned from its pictures is not valid any more.
                if (before.state == SourceState.RUNNING) all[i].watch.start(clock.getAsLong());
            }
        }
        for (Slot s : old) {
            if (kept.contains(s)) continue;
            s.gone = true;
            clear(s);
            if (s.config.measured()) around.view(s.config.place, null, false);
            gone.add(s);
        }
        for (Slot s : added) if (inMetres(s)) around.view(s.config.place, s.wide, s.config.mirror);
        slots = all;
        limits();
        if (state == State.READY) {
            for (Slot s : all) s.watch.ready(clock.getAsLong());
        }
        if (gone.isEmpty()) return;
        for (Slot s : gone) {
            if (find(all, s.config.id) != null) continue;
            turns.remove(s.config.id);
            plan.remove(s.config.id);
        }
        worker.execute(() -> {
            for (Slot s : gone) {
                arbiter.drop(s.config.id);
                for (Feature f : features) reset(f, s.config.id);
            }
        });
    }

    void state(String id, SourceState now) {
        Slot s = find(slots, id);
        if (s == null) return;
        if (now == SourceState.RUNNING && s.state != SourceState.RUNNING) {
            s.watch.start(clock.getAsLong());
            s.frozen.restart();
        }
        s.state = now;
        if (now != SourceState.RUNNING) clear(s);
    }

    /** Nothing is known any more of what this view has shown. Any thread. */
    private void clear(Slot s) {
        s.scene.clear();
        s.toldMs = 0;
        if (s.config.measured()) around.clear(s.config.place);
    }

    SourceState sourceState(String id) {
        Slot s = find(slots, id);
        return s == null ? SourceState.OPENING : s.state;
    }

    /** Any thread. */
    StallWatch.State flow(String id) {
        Slot s = find(slots, id);
        return s == null ? StallWatch.State.STARTING : flow(s);
    }

    Scene scene(String id) {
        Slot s = find(slots, id);
        return s == null ? new Scene() : s.scene;
    }

    /** When the last look at this view gave an answer, 0 for never. An unchanged picture that was left out does not count. Any thread. */
    long answeredMs(String id) {
        Slot s = find(slots, id);
        return s == null ? 0 : s.toldMs;
    }

    /** The lines of the lane; null for a view where nobody looks for them. */
    RoadWatch road(String id) {
        Slot s = find(slots, id);
        return s == null ? null : s.road;
    }

    /** Any thread. New pictures come from at least one view; always the same one is none. */
    boolean pictures() {
        for (Slot s : slots) {
            StallWatch.State flow = flow(s);
            if (s.state == SourceState.RUNNING && flow != StallWatch.State.NO_FRAMES && flow != StallWatch.State.FROZEN) return true;
        }
        return false;
    }

    /** Any thread. The detection really watches at least one view. */
    boolean watches() {
        if (state != State.READY) return false;
        for (Slot s : slots) if (watched(s)) return true;
        return false;
    }

    private boolean watched(Slot s) {
        return s.state == SourceState.RUNNING && flow(s) == StallWatch.State.RUNNING;
    }

    private boolean onlyRecorder() {
        for (Slot s : slots) if (!s.config.isRecorder()) return false;
        return slots.length > 0;
    }

    private StallWatch.State flow(Slot s) {
        StallWatch.State now = s.watch.check(clock.getAsLong(), detects());
        if (now != StallWatch.State.NO_FRAMES && s.frozen.frozen()) return StallWatch.State.FROZEN;
        if (s.seldom && state == State.READY && s.watch.check(clock.getAsLong(), false) == StallWatch.State.RUNNING) {
            return StallWatch.State.SELDOM;
        }
        if (now != StallWatch.State.RUNNING || !detects()) return now;
        return s.answers.tooSlow(clock.getAsLong(), plan.usefulMs(s.config.id)) ? StallWatch.State.TOO_SLOW : now;
    }

    private long keepMs() {
        int looked = 0;
        for (Slot s : slots) if (!s.seldom) looked++;
        return Math.min(MAX_RESULT_MS, plan.stallMs(looked));
    }

    /**
     * Whether a slow player may leave views out. Never when one of them is a view of the first player: that one is fast enough,
     * whatever a hot day or another app does to the measured speed. Nor with a part of the screen.
     */
    private static boolean mayLeaveOut(Slot[] all) {
        for (Slot s : all) if (s.config.measured() || s.config.isScreen()) return false;
        return true;
    }

    /** Worker. A view that has its turns again begins like a new one, so that nobody takes the time before for a fault. */
    private void seldom(Slot s, long now) {
        boolean seldom = plan.seldom(s.config.id);
        if (seldom == s.seldom) return;
        if (!seldom) {
            s.answers.again();
            s.watch.again(now);
        }
        s.seldom = seldom;
    }

    /** Without any answer for so long something is broken; before that the view only counts as not watched. */
    private void limits() {
        long ms = keepMs();
        for (Slot s : slots) {
            String id = s.config.id;
            s.watch.resultLimit(Math.max(ms, Math.max(BROKEN * plan.usefulMs(id), 2 * plan.gapMs(id))));
        }
    }

    private static Slot find(Slot[] all, String id) {
        for (Slot s : all) {
            if (s.config.id.equals(id)) return s;
        }
        return null;
    }

    // --- Pictures.

    /** The shape that the present sources need, so that the network is opened only once. */
    int firstWidth() {
        return strips() ? WideView.W : PLAIN_W;
    }

    int firstHeight() {
        return strips() ? WideView.H : PLAIN_H;
    }

    /**
     * Source thread. Whether the detector or the marks wait for this picture, so that it must not be left out to spare work.
     *
     * @param takenMs time of the picture, 0 when not known
     */
    boolean wants(String id, long takenMs) {
        Slot s = find(slots, id);
        long now = clock.getAsLong();
        if (closed || s == null || old(takenMs, now)) return false;
        if (greyWaits(s, id, takenMs, now)) return true;
        if (state != State.READY) return false;
        // Before the first offer the plan does not know the view.
        return (takenMs == 0 || takenMs != s.lookedTaken) && soon(s, now) && plan.next(id, now)
                && store.wants(s, takenMs > 0 ? takenMs : now, now);
    }

    /**
     * The views of the recorder come all at once, and the worker takes one after the other. So the last picture goes on to serve
     * the marks of each view that did not have its turn yet.
     */
    private boolean greyWaits(Slot s, String id, long takenMs, long now) {
        return plain && takenMs > 0 && takenMs != s.greyedTaken && greys.idle(now) && turns.open(id, now);
    }

    /** A thread that has hung in the player's own code comes back with a picture from before. */
    private static boolean old(long takenMs, long now) {
        return takenMs > 0 && now - takenMs > OLD_MS;
    }

    /** Source thread. @return false when the picture was dropped */
    boolean offer(String id, RawFrame frame) {
        Slot s = find(slots, id);
        long now = clock.getAsLong();
        if (closed || s == null || old(frame.takenMs(), now)) return false;
        came(s, id, frame.takenMs(), now);
        boolean ready = state == State.READY;
        boolean grey = plain;
        // Asked before the plain part of this same picture makes it busy, else the lines would lose each picture that both want.
        boolean idle = greys.idle(now);
        // With a new thing in the picture the detector may look sooner, so the plain part comes first.
        boolean taken = grey && greyOffer(s, id, frame, now);
        taken |= ready && lookOffer(s, id, frame, now);
        // Last, so that nothing else waits for it.
        return grey && s.road != null && idle && roadOffer(s, frame, now) || taken;
    }

    /** A new picture of this view is there. */
    private void came(Slot s, String id, long taken, long now) {
        s.watch.frame(now);
        if (s.cameMs != 0) s.apartMs += (Math.min(MOST_APART_MS, now - s.cameMs) - s.apartMs) * 0.2f;
        s.cameMs = now;
        s.cameTaken = taken;
        // Also while busy, otherwise one source could always come first.
        if (plain) turns.offered(id, now);
        if (state != State.READY) return;
        plan.offered(id, s.config.place, now);
        // What this picture shows counts, not where a thing is now: the picture is already half a second old, and so is what is known.
        long at = taken > 0 ? taken : now;
        plan.expected(id, inMetres(s) && around.expected(s.config.place, at));
        plan.side(metres && backwards() ? around.side(at) : null, now);
    }

    /** Source thread. The last picture of this view once more, for what it did not serve yet. @return false when it is not needed */
    boolean again(String id, RawFrame frame) {
        Slot s = find(slots, id);
        long now = clock.getAsLong();
        long at = frame.takenMs();
        if (closed || s == null || old(at, now)) return false;
        // Handing over has cost so much that this one was left out before.
        if (at > 0 && at != s.cameTaken) came(s, id, at, now);
        boolean taken = greyWaits(s, id, at, now) && greyOffer(s, id, frame, now);
        return state == State.READY && lookOffer(s, id, frame, now) || taken;
    }

    /** Only when the worker was idle as the picture came: of all looks this one matters least. */
    private boolean roadOffer(Slot s, RawFrame frame, long now) {
        try {
            boolean warns = on.contains(FeatureId.LANE_LEAVING);
            if (s.frozen.frozen() || !s.road.take(frame, motion, reversing, s.config.id.equals(watched), warns, now)) return false;
        } catch (RuntimeException e) {
            listener.onFault("frame", e);
            return false;
        }
        try {
            worker.execute(s.roadLook);
            return true;
        } catch (RejectedExecutionException e) {
            s.road.drop();
            return false; // Closed in this moment.
        }
    }

    private void roadLook(Slot s) {
        try {
            if (closed || s.gone) s.road.drop();
            else listener.onRoad(s.road.look(attention));
        } catch (RuntimeException e) {
            listener.onFault("road", e);
        }
    }

    private boolean greyOffer(Slot s, String id, RawFrame frame, long now) {
        Plain p = greys.fill(now);
        if (p == null) return false;
        boolean due = false;
        boolean handed = false;
        try {
            due = turns.due(id, now);
            if (!due) return false;
            s.greyedTaken = frame.takenMs(); // Also when it cannot be read.
            frame.grey(p.grey, Sight.GREY_W, Sight.GREY_H);
            p.slot = s;
            p.taken = frame.takenMs();
            p.came = now;
            p.readMs = Nap.took(now, clock.getAsLong(), 0);
            if (!greys.hand(p)) {
                due = false; // It has hung. Such a time says nothing about the pace, and others have had their turn since.
                return false;
            }
            worker.execute(p.step);
            handed = true;
            return true;
        } catch (RejectedExecutionException e) {
            return false; // Closed in this moment.
        } catch (RuntimeException e) {
            listener.onFault("frame", e);
            return false;
        } finally {
            if (!handed) greys.free(p);
            if (due && !handed) turns.finished(now, clock.getAsLong());
        }
    }

    /** Makes the picture ready for the detector when its view comes next. */
    private boolean lookOffer(Slot s, String id, RawFrame frame, long now) {
        Shape to = shape;
        if (to.strips != strips()) {
            reshapeSoon();
            return false;
        }
        long taken = frame.takenMs();
        if (taken > 0 && taken == s.lookedTaken || !soon(s, now) || !plan.next(id, now)) return false;
        Shot shot = store.fill(s, taken > 0 ? taken : now, now);
        if (shot == null) return false;
        boolean ready = false;
        try {
            shot.fill(s, frame, to, plain, s.cameMs);
            ready = true;
            fillMs += (Nap.took(now, clock.getAsLong(), fillMs) - fillMs) * 0.2f;
        } catch (RuntimeException e) {
            plan.failed(id, now);
            listener.onFault("frame", e);
        } finally {
            if (ready) store.ready(shot);
            else store.drop(shot);
        }
        if (ready) go();
        return ready;
    }

    /** The detector will be free and rested in a moment, as far as the usual time of a look tells it. */
    private boolean soon(Slot s, long now) {
        long since = lookStartMs;
        long left = since == 0 ? plan.restMs(now) : plan.averageMs() - (now - since);
        // The last picture of the recorder can still be read later, see again(); that of a camera is gone.
        return left <= SPARE_MS + fillMs + (s.config.isRecorder() ? 0 : s.apartMs);
    }

    private void reshapeSoon() {
        if (!store.claim()) return;
        try {
            looker.execute(reshape);
        } catch (RejectedExecutionException e) {
            store.free(); // Closed in this moment.
        }
    }

    /**
     * Begins the next look when the detector is free, has rested, and a picture is ready. Called after each of these three has
     * changed, so none of them can be missed. Any thread.
     */
    private void go() {
        if (closed || state != State.READY || !store.waiting()) return;
        long now = clock.getAsLong();
        long rest = plan.restMs(now);
        if (rest > 0) {
            if (!alarmed.compareAndSet(false, true)) return;
            try {
                alarm.in(rest, wake);
            } catch (RejectedExecutionException e) {
                alarmed.set(false); // Closed in this moment.
            }
            return;
        }
        Shot shot = store.start();
        if (shot == null) return;
        boolean handed = false;
        try {
            // The source or the shape has changed meanwhile. The next picture comes soon.
            if (shot.slot.gone || shot.shape != shape || now - shot.came > STALE_MS) return;
            plan.began(shot.slot.config.id, shot.came, now);
            shot.slot.lookedTaken = shot.taken;
            running = shot;
            lookStartMs = now;
            looker.execute(look);
            handed = true;
        } catch (RejectedExecutionException e) {
            // Closed in this moment.
        } finally {
            if (!handed) {
                lookStartMs = 0;
                store.over(shot);
                store.free();
            }
        }
    }

    private void wake() {
        alarmed.set(false);
        go();
    }

    /** Only straight strips are looked at, so the input can have just their shape. */
    private boolean strips() {
        for (Slot s : slots) {
            if (s.wide == null) return false;
        }
        return slots.length > 0;
    }

    /** About four times a second: for the features without pictures, and to end old alerts. */
    void tick() {
        if (closed || !ticking.compareAndSet(false, true)) return;
        worker.execute(tick);
    }

    /** The detector is closed on its thread after its current picture. */
    void close() {
        closed = true;
        for (Slot s : slots) clear(s);
        looker.execute(() -> {
            Detector d = detector;
            detector = null;
            closeQuietly(d);
        });
    }

    // --- Thread of the detector.

    private void load(LabelMap labels) {
        if (closed) return;
        try {
            closeQuietly(detector); // One that has hung and came back.
            detector = null;
            detector = opener.open();
            sizes(strips());
            failures = 0;
            this.labels = labels;
            readyMs = clock.getAsLong();
            state = State.READY;
            for (Slot s : slots) s.watch.ready(readyMs);
        } catch (DetectorException | RuntimeException | LinkageError | OutOfMemoryError e) {
            fail(e);
        }
        listener.onChange();
    }

    /** Until the first answer everything goes on to say that nothing is watched. */
    private void reopen() {
        if (state == State.FAILED) load(labels);
    }

    private void sizes(boolean strips) throws DetectorException {
        detector.shape(strips ? WideView.W : PLAIN_W, strips ? WideView.H : PLAIN_H);
        int w = detector.inputWidth();
        int h = detector.inputHeight();
        if (w < 1 || h < 1 || w > MAX_SIDE || h > MAX_SIDE) throw new DetectorException("input size");
        shape = new Shape(w, h, detector.keepsShape(), strips);
    }

    /** Views came or went, and another shape of the input fits better. */
    private void reshape() {
        try {
            if (closed || detector == null) return;
            sizes(strips());
        } catch (DetectorException | RuntimeException | LinkageError | OutOfMemoryError e) {
            fail(e);
        } finally {
            store.free();
        }
        go();
    }

    private void look() {
        Shot shot = running;
        long start = clock.getAsLong();
        shot.beganMs = start;
        shot.idleMs = idleSince == 0 ? -1 : start - idleSince;
        if (cpuMs < 0) cpuMs = cpu.getAsLong();
        boolean told = false;
        boolean handed = false;
        try {
            if (closed || shot.slot.gone || detector == null || state != State.READY) return;
            detector.calm(start - readyMs >= CALM_MS && !backwards());
            shot.count = detector.detect(shot.rgb, shot.width, shot.height, shot.raw);
            failures = 0;
            worked = true;
            way = detector.way();
            // Before the answer is handed over: it can be worked on before this thread goes on.
            finished(shot);
            told = true;
            worker.execute(shot.answer);
            handed = true;
        } catch (RejectedExecutionException e) {
            // Closed in this moment.
        } catch (DetectorException | RuntimeException | LinkageError | OutOfMemoryError e) {
            if (++failures >= MAX_FAILURES) fail(e);
            else listener.onFault("detect", e);
        } finally {
            if (!told) finished(shot);
            if (!handed) {
                store.over(shot);
                listener.onLost();
            }
            store.free();
        }
        go();
    }

    private void finished(Shot shot) {
        long end = clock.getAsLong();
        Detector d = detector;
        long worked = cpu.getAsLong();
        long work = cpuMs < 0 || worked < 0 ? -1 : worked - cpuMs;
        int threads = d == null ? 1 : d.threads();
        plan.finished(shot.beganMs, end, work, threads);
        if (speed.look(shot.beganMs, end, work, threads, strained)) Stats.get().event("player_" + speed.speed());
        Slot[] all = slots;
        plan.regular(mayLeaveOut(all) ? speed.speed().views(speed.looks(), all.length) : LookPlan.ALL);
        cpuMs = worked;
        shot.endedMs = idleSince = end;
        shot.runMs = Nap.took(shot.beganMs, end, 0);
        limits();
        lookStartMs = 0;
    }

    // --- Worker.

    /** One grey picture: frozen, places of the known objects, plain features. */
    private void step(Plain p) {
        Slot s = p.slot;
        byte[] grey = p.grey;
        long start = clock.getAsLong();
        try {
            if (closed || s.gone || start - p.came > STALE_MS) return;
            listener.onGrey(s.config, s.steppedMs == 0 ? 0 : start - s.steppedMs);
            s.steppedMs = start;
            boolean was = s.frozen.frozen();
            boolean frozen = s.frozen.look(grey, start, motion);
            // Before the marks go on, because their places depend on it.
            if (inMetres(s)) ownStill(s, p, frozen, start);
            boolean changed = follow(s, p, start);
            if (changed && !frozen && inMetres(s)) around.followed(s.config.place, s.tracker, s.greyTaken);
            if (s.stir.look(grey, start) && !motion.moving()) plan.moved(s.config.id, start);
            plan.still(s.config.id, s.stir.still());
            sight.objects = null;
            sight.grey = grey;
            sight.road = s.road == null ? null : road;
            if (s.road != null) s.road.copyTo(road);
            for (Feature f : features) {
                if (f.onTick()) continue;
                // An old picture says nothing about now; only its own report goes on.
                if (frozen && f.id() != FeatureId.PICTURE_LOST) rest(f, s);
                else if (!f.id().model) look(f, s, start);
            }
            if (closed || s.gone) return;
            if (frozen) clear(s);
            else if (changed) s.scene.fill(s.tracker, s.greyTaken);
            Alert before = alert;
            alert(start);
            // Mostly nothing is new; the tick tells the rest.
            if (changed || frozen != was || alert != before) listener.onChange();
        } catch (RuntimeException e) {
            // It costs this picture. Without this it would end the thread, and with it the process.
            listener.onFault("step", e);
        } finally {
            turns.finished(start - p.readMs, clock.getAsLong());
            greys.free(p);
        }
    }

    /** Pictures that do not change any more say nothing, and while reversing the car counts as moving. */
    private void ownStill(Slot s, Plain p, boolean frozen, long now) {
        long taken = p.taken > 0 ? p.taken : now;
        boolean stands = !frozen && ownStill.look(s.config.place.ordinal(), p.grey, taken) && !backwards();
        stillMs = stands ? now : 0;
        around.still(stands, taken);
    }

    /** The known objects go on with the picture; those that were not seen for long are forgotten. @return true when there are or were any */
    private boolean follow(Slot s, Plain p, long now) {
        boolean had = s.tracker.count > 0;
        place(s, p.grey, p.taken > 0 ? p.taken : now);
        s.tracker.forget(now, keepMs(s));
        return had;
    }

    /**
     * The places of the known objects belong to this picture from now on. Also after a long gap: what stands there still is found
     * again, and anything else is lost, which is better than a mark at its old place.
     */
    private void place(Slot s, byte[] grey, long taken) {
        if (s.grey == null) s.grey = new byte[grey.length];
        else mover.move(s.grey, grey, s.tracker);
        System.arraycopy(grey, 0, s.grey, 0, grey.length);
        s.greyTaken = taken;
    }

    /** The detector has looked at one picture. */
    private void answer(Shot shot) {
        Slot s = shot.slot;
        WideView wide = shot.view;
        boolean used = false;
        try {
            if (closed || s.gone || state != State.READY) return;
            long now = clock.getAsLong();
            if (now - shot.came > ANSWER_MOST_MS) return;
            float start = minScore - (wide == null ? 0 : STRAIGHT_BONUS);
            post.run(shot.raw, shot.count, labels, Math.max(LEAST_SCORE, start - KNOWN_BONUS), wide,
                    (float) shot.width / shot.height);
            if (post.has(Kind.OBJECT)) InTheWay.keep(post, wide, s.config.zone());
            // While the boxes are still shares of the strip.
            boolean metres = wide != null && inMetres(s);
            if (metres) around.look(s.config.place, post, start, shot.taken > 0 ? shot.taken : shot.came);
            if (wide != null) straighten(wide);
            // Before the lost ones are left out: a vehicle that has just gone past was close all the same.
            boolean close = false;
            for (int i = 0; i < post.count; i++) {
                Detection d = post.found[i];
                close |= post.kinds[i].rolls() && d.score >= start && (d.bottom - d.top) * post.kinds[i].sizeFactor >= BESIDE_SIZE;
            }
            // The answer belongs to the picture of the look. Mostly newer ones have come meanwhile, else the marks go on with this one.
            long placed = shot.taken > 0 ? shot.taken : shot.came;
            if (shot.hasGrey) {
                if (s.grey != null && s.greyTaken >= placed) mover.move(shot.grey, s.grey, post);
                else place(s, shot.grey, placed);
                placed = s.greyTaken;
                s.stir.looked(shot.grey);
            }
            long gap = s.answeredMs == 0 ? 0 : now - s.answeredMs;
            pace(s, shot, now);
            s.tracker.update(post, shot.came, s.keepMs, start);
            if (metres) {
                around.linked(s.config.place, post, s.tracker);
                // Its boxes belong to the newest picture already, and what they tell about the speeds is needed at once.
                if (!s.frozen.frozen()) around.followed(s.config.place, s.tracker, placed);
                around.measure(s.config.place, s.tracker, placed);
            }
            for (int i = 0; i < s.tracker.count; i++) {
                Track t = s.tracker.tracks[i];
                t.calm();
                if (!metres) t.noPlace();
                if (!t.matched || !t.kind.moves()) continue;
                float size = t.height() * t.kind.sizeFactor;
                close |= size >= Thresholds.MEDIUM || t.confirmed && size >= COMING_SIZE && t.growth >= Thresholds.SLOW_GROWTH;
            }
            plan.found(s.config.id, close, now);
            boolean frozen = s.frozen.frozen();
            sight.objects = s.tracker;
            sight.grey = shot.hasGrey ? s.grey : null;
            for (Feature f : features) {
                if (f.onTick() || !f.id().model) continue;
                if (frozen) rest(f, s);
                else look(f, s, now);
            }
            if (closed || s.gone) return;
            if (frozen) clear(s);
            else {
                s.scene.fill(s.tracker, placed);
                s.toldMs = s.answeredMs;
            }
            s.watch.result(now);
            used = true;
            listener.onLook(s.config, way, shot.runMs, shot.taken, now);
            listener.onTimes(s.config, shot.taken > 0 ? shot.beganMs - shot.taken : -1, shot.beganMs - shot.came, shot.idleMs,
                    now - shot.endedMs, gap);
            if (!frozen) listener.onTracks(s.config, s.tracker, labels, placed, now);
            alert(now);
            listener.onChange();
        } catch (RuntimeException e) {
            listener.onFault("answer", e);
        } finally {
            store.over(shot);
            if (!used) listener.onLost();
        }
    }

    /** From the strip back to the picture of the camera. The own car is no object. */
    private void straighten(WideView w) {
        for (int i = post.count - 1; i >= 0; i--) {
            if (w.ownCar(post.found[i], post.kinds[i])) post.remove(i);
            else w.toPicture(post.found[i]);
        }
    }

    /**
     * The sources share one detector, so on a slow player each one is looked at rarely. Objects must be remembered from one
     * look to the next, and when that takes too long, the user must know it.
     */
    private void pace(Slot s, Shot shot, long now) {
        s.answers.answer(now, plan.usefulMs(s.config.id), plan.lateMs(s.config.id));
        s.answeredMs = now;
        s.lookRunMs = shot.runMs;
        s.keepMs = keepMs(s);
    }

    /** So long a thing stays without a new look at it, as long as it can be followed in the picture, see Tracker. */
    private long keepMs(Slot s) {
        // Another look would have told nothing new, so it was left out.
        if (s.stir.still()) return MAX_RESULT_MS;
        long usual = s.answers.gapMs();
        if (usual == 0) return FIRST_KEEP_MS;
        // The plan can have changed since the last looks, and then the next one comes later than they did.
        long gap = Math.max(usual, plan.gapMs(s.config.id));
        // The detector misses a thing now and then, so one look without it is allowed while the picture there stays the same,
        // see Tracker. Longer, and most boxes would stand where nothing is any more.
        // But always until the next answer is there: it comes one look and the wait for a picture after the usual time.
        long next = gap + s.lookRunMs + ANSWER_MS;
        return Math.max(KEEP_MS, Math.min(MAX_RESULT_MS, Math.max(next, gap * 3 / 2)));
    }

    private void onTick() {
        ticking.set(false);
        if (closed) return;
        long now = clock.getAsLong();
        long passed = Math.min(TICK_MOST_MS, now - tickedMs);
        tickedMs = now;
        if (hangs(passed) && state == State.READY) {
            failedMs = now;
            state = State.FAILED;
            for (Slot s : slots) clear(s);
            listener.onFault("detector_hangs", null);
            listener.onChange();
        }
        for (Slot s : slots) seldom(s, now);
        openAgain(now);
        blind = onlyRecorder() && !pictures();
        sight.objects = null;
        sight.grey = null;
        for (Slot s : slots) {
            for (Feature f : features) {
                if (f.onTick()) look(f, s, now);
                else if (!mayLook(f, s)) rest(f, s);
            }
        }
        Alert before = alert;
        alert(now);
        if (alert != before) listener.onChange();
        for (Slot s : slots) {
            listener.onWatched(s.config, state == State.READY && watched(s), passed);
        }
        listener.onSituation(situation(now), passed);
        listener.onStands(stillMs != 0 && now - stillMs <= TICK_MOST_MS, motion.known() && !motion.moving(), passed);
        // Every end of a rest has its alarm; this one is for an alarm that does not come.
        go();
    }

    /** After a hanging look this waits behind it: when that never ends, nothing more can be done in this process. */
    private void openAgain(long now) {
        if (state == State.READY && reopened > 0 && now - readyMs > GOOD_MS) reopened = 0;
        if (state != State.FAILED || !worked || reopened == REOPEN_MS.length || now - failedMs < REOPEN_MS[reopened]) return;
        reopened++;
        failedMs = now;
        try {
            looker.execute(reopen);
        } catch (RejectedExecutionException e) {
            // Closed in this moment.
        }
    }

    /** Adds up the time of the present look from tick to tick, because a player that sleeps for hours in the middle of one is no fault. */
    private boolean hangs(long passed) {
        long since = lookStartMs;
        if (since == 0 || since != hungLook) {
            hungLook = since;
            hungMs = 0;
            return false;
        }
        hungMs += passed;
        return hungMs > HANG_MS;
    }

    private boolean mayLook(Feature f, Slot s) {
        FeatureId id = f.id();
        // Nothing it could look for, see FeatureGate.
        if (id == FeatureId.LOW_OBSTACLE && (labels == null || !labels.knowsLowThings)) return false;
        return !s.gone && on.contains(id) && !broken.contains(id)
                && FeatureGate.setUp(id, f, s.config) == Reason.NONE && FeatureGate.speed(id, motion) == Reason.NONE;
    }

    private void rest(Feature f, Slot s) {
        if (!s.looking.remove(f.id())) return;
        drop(f.id(), s);
        reset(f, s.config.id);
    }

    /** Colour means an alert and nothing else, so it goes at once, and not only with the next answer. */
    private void drop(FeatureId f, Slot s) {
        arbiter.drop(f, s.config.id);
        if (!s.tracker.calm(f)) return;
        s.scene.levels(s.tracker);
        listener.onChange();
    }

    private void look(Feature f, Slot s, long now) {
        FeatureId id = f.id();
        if (!mayLook(f, s)) {
            rest(f, s);
            return;
        }
        s.looking.add(id);
        sight.source = s.config;
        sight.state = s.state;
        sight.flow = flow(s);
        sight.motion = motion;
        sight.backwards = backwards();
        sight.now = now;
        sight.keepMs = s.keepMs;
        sight.blind = blind;
        arbiter.begin(id, s.config.id, now, keepMs());
        try {
            f.look(sight, arbiter);
            featureFailures[id.ordinal()] = 0;
        } catch (RuntimeException e) {
            drop(id, s);
            listener.onFault("feature_" + id, e);
            if (++featureFailures[id.ordinal()] < MAX_FAILURES) return;
            Set<FeatureId> more = EnumSet.copyOf(broken);
            more.add(id);
            broken = more;
        }
    }

    private void reset(Feature f, String sourceId) {
        try {
            f.reset(sourceId);
        } catch (RuntimeException e) {
            listener.onFault("feature_reset", e);
        }
    }

    private void alert(long now) {
        arbiter.update(now);
        alert = arbiter.alert;
        synchronized (toneLock) {
            // A tone waits here until the main thread takes it.
            if (arbiter.tone.compareTo(tone) > 0) tone = arbiter.tone;
        }
    }

    /** See {@link #REOPEN_MS} for what comes then. */
    private void fail(Throwable t) {
        failedMs = clock.getAsLong();
        state = State.FAILED;
        for (Slot s : slots) clear(s);
        Detector d = detector;
        detector = null;
        closeQuietly(d);
        listener.onFault("detector", t);
    }

    private void closeQuietly(Detector d) {
        if (d == null) return;
        try {
            d.close();
        } catch (RuntimeException e) {
            listener.onFault("detector_close", e);
        }
    }
}
