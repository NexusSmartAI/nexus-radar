/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import com.hadesvault.radar.core.car.Attention;
import com.hadesvault.radar.core.detect.BoxMover;
import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Detector;
import com.hadesvault.radar.core.detect.DetectorException;
import com.hadesvault.radar.core.detect.InTheWay;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.LabelMap;
import com.hadesvault.radar.core.detect.LookPlan;
import com.hadesvault.radar.core.detect.PostProcess;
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
 * a slow look holds up nothing else. Each thread has its own picture buffer. While a thread is busy new pictures are dropped
 * for it, so it always continues with the newest one, and the sources take turns, see {@link LookPlan}.
 */
public final class Engine {
    static final int MAX_RAW = PostProcess.MAX_RAW;
    static final int MAX_SIDE = 1024;
    private static final int MAX_FAILURES = 3;
    /** See SourceConfig: a view in the video of the player's recorder. */
    private static final String RECORDER = "rec:";
    /** Input of the network for pictures of the usual shape. */
    static final int PLAIN_W = 480, PLAIN_H = 256;
    /** In a straight picture the detector is much surer about what is there, and makes fewer mistakes. Measured, see MODEL_CARD.md. */
    private static final float STRAIGHT_BONUS = 0.1f;
    /** A known object needs so much less to be still there. */
    private static final float KNOWN_BONUS = 0.15f;
    private static final float LEAST_SCORE = 0.25f;
    /** After so long the library hangs; the plain features go on without it. Counted only while the player is awake. */
    static final long HANG_MS = 20_000;
    /** The ways of the detector are not tried in the first minute, when the player has enough to do. */
    static final long CALM_MS = 60_000;
    /** Between two ticks. A longer time means that the player has slept or was held up, and not only the library. */
    private static final long TICK_MOST_MS = 1000;
    /** Even with many sources an older answer must not count as working. */
    private static final long MAX_RESULT_MS = 4000;

    /**
     * With a longer time between two looks at a source, detection is not called running: a walking person has gone several
     * metres in the meantime, and it takes two looks before anything is shown.
     */
    static final long USEFUL_MS = 2000;
    private static final long KEEP_MS = 600;
    /** The time between two looks is not always the same. */
    private static final long ANSWER_MS = 150;
    /** The same before the pace is known. */
    private static final long FIRST_KEEP_MS = 1500;
    /** After a longer gap two pictures cannot be compared. */
    private static final long FOLLOW_MS = 1000;
    /** So a long stop of the pictures is forgotten soon. */
    private static final long MAX_PACE_MS = 20_000;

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

        /** What is followed now, after each look. Worker thread, and only during the call. @param placedMs time of the picture that the places belong to */
        default void onTracks(SourceConfig view, Tracker things, LabelMap labels, long placedMs, long now) {
        }

        /** One look for the lines of the lane is over. Worker thread. */
        default void onRoad(long runMs) {
        }
    }

    /** Everything about one source. */
    private static final class Slot {
        final SourceConfig config;
        final StallWatch watch = new StallWatch();
        final FrozenWatch frozen = new FrozenWatch();
        final Scene scene = new Scene();
        volatile SourceState state = SourceState.OPENING;
        volatile boolean gone;
        /** Measured time between two looks of the detector, 0 when not known. Only the worker writes it. */
        volatile long paceMs;
        volatile boolean tooSlow;
        // Worker only.
        final Tracker tracker = new Tracker();
        /** Time of the last look of the detector; 0 before the first. */
        long lookMs;
        long keepMs = Tracker.KEEP_MS;
        /** Null for a camera whose picture goes to the detector as it is. */
        final WideView wide;
        /** Null for all but the front view of the recorder. */
        final RoadWatch road;
        /** One look for the lines; always the same object, so that none is made for a picture. */
        Runnable roadLook;
        final Stir stir = new Stir();
        /** The newest grey picture of this source, that the places of the objects belong to. */
        byte[] grey;
        long greyMs;
        long greyTaken;
        /** Features that may look now; the others start fresh when they may again. */
        final Set<FeatureId> looking = EnumSet.noneOf(FeatureId.class);

        Slot(SourceConfig config) {
            this.config = config;
            // The views of the recorder are known: always the same lens and the same places.
            wide = config.id.startsWith(RECORDER) ? WideView.of(config.place) : null;
            road = RoadWatch.of(config);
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
    private final LookPlan plan;
    private final AtomicBoolean busy = new AtomicBoolean();
    /** The detector or its buffers are in use, until the worker has taken over the answer. */
    private final AtomicBoolean looking = new AtomicBoolean();
    private final AtomicBoolean ticking = new AtomicBoolean();
    private final Runnable step = this::step;
    private final Runnable look = this::look;
    private final Runnable answer = this::answer;
    private final Runnable reshape = this::reshape;
    private final Runnable tick = this::onTick;

    private volatile Slot[] slots = {};
    /** Null without a detector. */
    private volatile State state;
    private volatile LabelMap labels;
    private volatile boolean closed;
    private volatile Motion motion = Motion.UNKNOWN;
    private volatile float minScore = 0.5f;
    private volatile Set<FeatureId> on = EnumSet.allOf(FeatureId.class);
    private volatile Set<FeatureId> broken = EnumSet.noneOf(FeatureId.class);
    private volatile Alert alert = Alert.NONE;
    private final Object toneLock = new Object();
    private AlertLevel tone = AlertLevel.NONE;

    // The picture buffers belong to the thread that has set busy, and then to its step.
    private final byte[] grey = new byte[Sight.GREY_W * Sight.GREY_H];
    private Slot current;
    private long currentTaken;

    // These belong to the one who has set looking.
    private byte[] rgb;
    /** The wide picture before it is made straight; null as long as no view needs it. */
    private byte[] wide;
    private final byte[] lookGrey = new byte[Sight.GREY_W * Sight.GREY_H];
    private int width;
    private int height;
    private boolean keepsShape;
    private int currentWidth;
    private int currentHeight;
    private Slot looked;
    private boolean lookHasGrey;
    private long lookTaken;
    /** When the picture of the present look came. */
    private long lookCame;
    private int rawCount;
    /** The shape that was asked for last. */
    private boolean strips;
    /** The input is big enough for a strip. */
    private boolean straight;
    /** The picture of the present look is made straight first; null when not. */
    private WideView lookWide;
    private final Detection[] raw = Detection.array(MAX_RAW);

    /** Start of the present look, 0 between two looks. */
    private volatile long lookStartMs;
    private volatile long readyMs;
    private volatile long runMs;
    private volatile boolean reversing;
    private volatile Attention attention = Attention.NONE;
    private volatile String watched;

    /** Thread of the detector only. */
    private Detector detector;
    private int failures;
    private volatile String way = "";

    // Worker only.
    private long tickedMs;
    /** Start of the look that the time belongs to. */
    private long hungLook;
    private long hungMs;
    private final int[] featureFailures = new int[FeatureId.values().length];
    private final PostProcess post = new PostProcess();
    private final BoxMover mover = new BoxMover(Sight.GREY_W, Sight.GREY_H);
    private final Arbiter arbiter = new Arbiter();
    private final Sight sight = new Sight();
    private final RoadMarks road = new RoadMarks();

    /** For the tests: one thread for all, and nothing known about the processor. */
    Engine(Executor worker, LongSupplier clock, Listener listener, List<Feature> features) {
        this(worker, worker, 4, clock, () -> -1, listener, features);
    }

    /**
     * @param looker   one thread for the detector
     * @param cpu      time that all threads of the app have worked, in ms, or -1
     * @param features new objects for this engine only
     */
    Engine(Executor worker, Executor looker, int cores, LongSupplier clock, LongSupplier cpu, Listener listener,
            List<Feature> features) {
        this.worker = worker;
        this.looker = looker;
        this.cpu = cpu;
        plan = new LookPlan(cores);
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
        looker.execute(() -> load(labels, opener));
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
        plan.motion(m, reversing);
    }

    /** What the car itself says. */
    void reversing(boolean now) {
        if (reversing == now) return;
        reversing = now;
        plan.motion(motion, now);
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
        for (int i = 0; i < all.length; i++) {
            SourceConfig c = wanted.get(i);
            Slot before = find(old, c.id);
            if (before != null && before.config.same(c)) {
                all[i] = before;
                kept.add(before);
                continue;
            }
            Slot fresh = all[i] = new Slot(c.copy());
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
            s.scene.clear();
            gone.add(s);
        }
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
        if (now != SourceState.RUNNING) s.scene.clear();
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

    /** The lines of the lane; null for a view where nobody looks for them. */
    RoadWatch road(String id) {
        Slot s = find(slots, id);
        return s == null ? null : s.road;
    }

    private StallWatch.State flow(Slot s) {
        StallWatch.State now = s.watch.check(clock.getAsLong(), detects());
        if (now != StallWatch.State.NO_FRAMES && s.frozen.frozen()) return StallWatch.State.FROZEN;
        return now == StallWatch.State.RUNNING && detects() && s.tooSlow ? StallWatch.State.TOO_SLOW : now;
    }

    private long keepMs() {
        return Math.min(MAX_RESULT_MS, plan.stallMs(slots.length));
    }

    private void limits() {
        long ms = keepMs();
        for (Slot s : slots) s.watch.resultLimit(s.tooSlow ? Math.max(ms, 2 * s.paceMs) : ms);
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

    /** Source thread. @return false when the picture was dropped */
    boolean offer(String id, RawFrame frame) {
        Slot s = find(slots, id);
        if (closed || s == null) return false;
        long now = clock.getAsLong();
        s.watch.frame(now);
        boolean ready = state == State.READY;
        boolean grey = plain;
        // Also while busy, otherwise one source could always come first.
        if (grey) turns.offered(id, now);
        if (ready) plan.offered(id, s.config.place, now);
        // Asked before the plain part of this same picture makes it busy, else the lines would lose each picture that both want.
        boolean idle = !busy.get();
        // With a new thing in the picture the detector may look sooner, so the plain part comes first.
        boolean taken = grey && plainOffer(s, id, frame, now);
        taken |= ready && lookOffer(s, id, frame, now);
        // Last, so that nothing else waits for it.
        return grey && s.road != null && idle && roadOffer(s, frame, now) || taken;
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

    private boolean plainOffer(Slot s, String id, RawFrame frame, long now) {
        if (!busy.compareAndSet(false, true)) return false;
        boolean handed = false;
        try {
            if (!turns.due(id, now)) return false;
            frame.grey(grey, Sight.GREY_W, Sight.GREY_H);
            currentTaken = frame.takenMs();
            current = s;
            worker.execute(step);
            handed = true;
            return true;
        } catch (RejectedExecutionException e) {
            return false; // Closed in this moment.
        } catch (RuntimeException e) {
            listener.onFault("frame", e);
            return false;
        } finally {
            if (!handed) busy.set(false);
        }
    }

    private boolean lookOffer(Slot s, String id, RawFrame frame, long now) {
        if (!looking.compareAndSet(false, true)) return false;
        boolean handed = false;
        try {
            if (state != State.READY) return false;
            if (strips != strips()) {
                looker.execute(reshape);
                handed = true;
                return false;
            }
            if (!plan.due(id, now)) return false;
            lookWide = straight ? s.wide : null;
            if (lookWide != null) {
                if (wide == null) wide = new byte[WideView.FROM_W * WideView.FROM_H * 3];
                frame.rgb(wide, WideView.FROM_W, WideView.FROM_H);
                fit(WideView.W, WideView.H);
            } else {
                fit(frame.width(), frame.height());
                frame.rgb(rgb, currentWidth, currentHeight);
            }
            lookHasGrey = plain;
            if (lookHasGrey) frame.grey(lookGrey, Sight.GREY_W, Sight.GREY_H);
            lookTaken = frame.takenMs();
            looked = s;
            lookStartMs = lookCame = now;
            looker.execute(look);
            handed = true;
            return true;
        } catch (RejectedExecutionException e) {
            return false; // Closed in this moment.
        } catch (RuntimeException e) {
            listener.onFault("frame", e);
            return false;
        } finally {
            if (!handed) {
                lookStartMs = 0;
                looking.set(false);
            }
        }
    }

    /** Only straight strips are looked at, so the input can have just their shape. */
    private boolean strips() {
        for (Slot s : slots) {
            if (s.wide == null) return false;
        }
        return slots.length > 0;
    }

    /** The size of the picture for the detector, see {@link Detector#keepsShape()}. */
    private void fit(int w, int h) {
        currentWidth = width;
        currentHeight = height;
        if (!keepsShape || w < 1 || h < 1) return;
        float scale = Math.min((float) width / w, (float) height / h);
        currentWidth = Math.max(1, Math.min(width, Math.round(w * scale)));
        currentHeight = Math.max(1, Math.min(height, Math.round(h * scale)));
    }

    /** About four times a second: for the features without pictures, and to end old alerts. */
    void tick() {
        if (closed || !ticking.compareAndSet(false, true)) return;
        worker.execute(tick);
    }

    /** The detector is closed on its thread after its current picture. */
    void close() {
        closed = true;
        for (Slot s : slots) s.scene.clear();
        looker.execute(() -> {
            Detector d = detector;
            detector = null;
            closeQuietly(d);
        });
    }

    // --- Thread of the detector.

    private void load(LabelMap labels, Opener opener) {
        if (closed) return;
        try {
            detector = opener.open();
            strips = strips();
            sizes();
            this.labels = labels;
            readyMs = clock.getAsLong();
            state = State.READY;
            for (Slot s : slots) s.watch.ready(readyMs);
        } catch (DetectorException | RuntimeException | LinkageError | OutOfMemoryError e) {
            fail(e);
        }
        listener.onChange();
    }

    private void sizes() throws DetectorException {
        detector.shape(strips ? WideView.W : PLAIN_W, strips ? WideView.H : PLAIN_H);
        int w = detector.inputWidth();
        int h = detector.inputHeight();
        if (w < 1 || h < 1 || w > MAX_SIDE || h > MAX_SIDE) throw new DetectorException("input size");
        if (rgb == null || rgb.length != w * h * 3) rgb = new byte[w * h * 3];
        straight = w >= WideView.W && h >= WideView.H;
        width = w;
        height = h;
        keepsShape = detector.keepsShape();
    }

    /** Views came or went, and another shape of the input fits better. */
    private void reshape() {
        try {
            if (closed || detector == null) return;
            strips = strips();
            sizes();
        } catch (DetectorException | RuntimeException | LinkageError | OutOfMemoryError e) {
            fail(e);
        } finally {
            looking.set(false);
        }
    }

    private void look() {
        Slot s = looked;
        long start = clock.getAsLong();
        long worked = cpu.getAsLong();
        boolean told = false;
        boolean handed = false;
        try {
            if (closed || s.gone || detector == null || state != State.READY) return;
            detector.calm(start - readyMs >= CALM_MS && !reversing && motion.choice != Motion.Choice.REVERSING);
            if (lookWide != null) lookWide.fill(wide, rgb);
            rawCount = detector.detect(rgb, currentWidth, currentHeight, raw);
            failures = 0;
            way = detector.way();
            // Before the answer is handed over: it can be worked on, and the next look begin, before this thread goes on.
            finished(start, worked);
            told = true;
            worker.execute(answer);
            handed = true;
        } catch (RejectedExecutionException e) {
            // Closed in this moment.
        } catch (DetectorException | RuntimeException | LinkageError | OutOfMemoryError e) {
            if (++failures >= MAX_FAILURES) fail(e);
            else listener.onFault("detect", e);
        } finally {
            if (!told) finished(start, worked);
            if (!handed) looking.set(false);
        }
    }

    private void finished(long start, long worked) {
        long end = clock.getAsLong();
        Detector d = detector;
        plan.finished(start, end, worked < 0 ? -1 : cpu.getAsLong() - worked, d == null ? 1 : d.threads());
        runMs = Nap.took(start, end, 0);
        limits();
        lookStartMs = 0;
    }

    // --- Worker.

    /** One grey picture: frozen, places of the known objects, plain features. */
    private void step() {
        Slot s = current;
        long start = clock.getAsLong();
        try {
            if (closed || s.gone) return;
            boolean was = s.frozen.frozen();
            boolean frozen = s.frozen.look(grey, start, motion);
            boolean changed = follow(s, start);
            if (s.stir.look(grey, start) && !motion.moving()) plan.moved(s.config.id, start);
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
            if (frozen) s.scene.clear();
            else if (changed) s.scene.fill(s.tracker, s.greyTaken);
            Alert before = alert;
            alert(start);
            // Mostly nothing is new; the tick tells the rest.
            if (changed || frozen != was || alert != before) listener.onChange();
        } finally {
            turns.finished(start, clock.getAsLong());
            busy.set(false);
        }
    }

    /** The known objects go on with the picture; those that were not seen for long are forgotten. @return true when there are or were any */
    private boolean follow(Slot s, long now) {
        boolean had = s.tracker.count > 0;
        if (s.grey == null) s.grey = new byte[grey.length];
        else if (had && now - s.greyMs <= FOLLOW_MS) mover.move(s.grey, grey, s.tracker);
        System.arraycopy(grey, 0, s.grey, 0, grey.length);
        s.greyMs = now;
        s.greyTaken = currentTaken > 0 ? currentTaken : now;
        s.tracker.forget(now, s.keepMs);
        return had;
    }

    /** The detector has looked at one picture. */
    private void answer() {
        Slot s = looked;
        try {
            if (closed || s.gone || state != State.READY) return;
            long now = clock.getAsLong();
            float start = minScore - (lookWide == null ? 0 : STRAIGHT_BONUS);
            post.run(raw, rawCount, labels, Math.max(LEAST_SCORE, start - KNOWN_BONUS), lookWide,
                    (float) currentWidth / currentHeight);
            if (post.has(Kind.OBJECT)) InTheWay.keep(post, lookWide, s.config.zone());
            if (lookWide != null) straighten(lookWide);
            // The answer belongs to the picture of the look; meanwhile newer ones have come.
            boolean newer = lookHasGrey && s.grey != null && s.greyMs >= now - FOLLOW_MS;
            for (int i = 0; newer && i < post.count; i++) mover.move(lookGrey, s.grey, post.found[i]);
            pace(s, now);
            s.tracker.update(post, lookCame, s.keepMs, start);
            boolean near = false;
            boolean any = false;
            for (int i = 0; i < s.tracker.count; i++) {
                Track t = s.tracker.tracks[i];
                t.level = AlertLevel.NONE;
                any = true;
                near |= t.height() * t.kind.sizeFactor >= Thresholds.MEDIUM;
            }
            plan.found(s.config.id, any, near);
            boolean frozen = s.frozen.frozen();
            sight.objects = s.tracker;
            sight.grey = newer ? s.grey : lookHasGrey ? lookGrey : null;
            for (Feature f : features) {
                if (f.onTick() || !f.id().model) continue;
                if (frozen) rest(f, s);
                else look(f, s, now);
            }
            if (closed || s.gone) return;
            if (frozen) s.scene.clear();
            else s.scene.fill(s.tracker, newer ? s.greyTaken : lookTaken > 0 ? lookTaken : now);
            s.watch.result(now);
            listener.onLook(s.config, way, runMs, lookTaken, now);
            if (!frozen) listener.onTracks(s.config, s.tracker, labels, newer ? s.greyTaken : lookTaken > 0 ? lookTaken : now, now);
            alert(now);
            listener.onChange();
        } catch (RuntimeException e) {
            listener.onFault("answer", e);
        } finally {
            looking.set(false);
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
    private void pace(Slot s, long now) {
        if (s.lookMs != 0) {
            long gap = Math.min(MAX_PACE_MS, now - s.lookMs);
            s.paceMs = s.paceMs == 0 ? gap : (s.paceMs + gap) / 2;
        }
        s.lookMs = now;
        // Leaving needs a clearly better pace, so that the message does not flicker.
        s.tooSlow = s.paceMs > (s.tooSlow ? USEFUL_MS * 4 / 5 : USEFUL_MS);
        // The detector misses a thing now and then, so one look without it is allowed while the picture there stays the same,
        // see Tracker. Longer, and most boxes would stand where nothing is any more.
        // But always until the next answer is there: it comes one look and the wait for a picture after the usual time.
        long next = s.paceMs + runMs + ANSWER_MS;
        s.keepMs = s.paceMs == 0 ? FIRST_KEEP_MS
                : Math.max(KEEP_MS, Math.min(MAX_RESULT_MS, Math.max(next, s.paceMs * 3 / 2)));
    }

    private void onTick() {
        ticking.set(false);
        if (closed) return;
        long now = clock.getAsLong();
        if (hangs(now) && state == State.READY) {
            state = State.FAILED;
            for (Slot s : slots) s.scene.clear();
            listener.onFault("detector_hangs", null);
            listener.onChange();
        }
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
    }

    /** Adds up the time of the present look from tick to tick, because a player that sleeps for hours in the middle of one is no fault. */
    private boolean hangs(long now) {
        long passed = Math.min(TICK_MOST_MS, now - tickedMs);
        tickedMs = now;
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
        arbiter.drop(f.id(), s.config.id);
        reset(f, s.config.id);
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
        sight.now = now;
        sight.keepMs = s.keepMs;
        arbiter.begin(id, s.config.id, now, keepMs());
        try {
            f.look(sight, arbiter);
            featureFailures[id.ordinal()] = 0;
        } catch (RuntimeException e) {
            arbiter.drop(id, s.config.id);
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

    /** No second try: a broken model would only cost time and hide the truth. */
    private void fail(Throwable t) {
        state = State.FAILED;
        for (Slot s : slots) s.scene.clear();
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
