package com.hadesvault.radar.core;

import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Detector;
import com.hadesvault.radar.core.detect.DetectorException;
import com.hadesvault.radar.core.detect.LabelMap;
import com.hadesvault.radar.core.detect.PostProcess;
import com.hadesvault.radar.core.detect.Tracker;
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
 * From the pictures of all sources to one alert. Pictures come from the source threads; everything else runs on one
 * worker thread with one picture buffer. While the worker is busy new pictures are dropped, so it always continues with
 * the newest one, and the sources take turns.
 */
public final class Engine {
    static final int MAX_RAW = 100;
    static final int MAX_SIDE = 1024;
    private static final int MAX_FAILURES = 3;
    /** Even with many sources an older answer must not count as working. */
    private static final long MAX_RESULT_MS = 4000;

    public enum State { LOADING, READY, FAILED }

    interface Opener {
        Detector open() throws DetectorException;
    }

    interface Listener {
        /** A new scene, alert or state. Worker thread. */
        void onChange();

        /** Worker or source thread. */
        void onFault(String tag, Throwable t);
    }

    /** Everything about one source. */
    private static final class Slot {
        final SourceConfig config;
        final StallWatch watch = new StallWatch();
        final FrozenWatch frozen = new FrozenWatch();
        final Scene scene = new Scene();
        volatile SourceState state = SourceState.OPENING;
        volatile boolean gone;
        // Worker only.
        final Tracker tracker = new Tracker();
        /** Features that may look now; the others start fresh when they may again. */
        final Set<FeatureId> looking = EnumSet.noneOf(FeatureId.class);

        Slot(SourceConfig config) {
            this.config = config;
        }
    }

    private final Executor worker;
    private final LongSupplier clock;
    private final Listener listener;
    private final List<Feature> features;
    /** The grey picture is needed. */
    private volatile boolean plain;
    private final Turns turns = new Turns();
    private final AtomicBoolean busy = new AtomicBoolean();
    private final AtomicBoolean ticking = new AtomicBoolean();
    private final Runnable step = this::step;
    private final Runnable tick = this::onTick;

    private volatile Slot[] slots = {};
    /** Null without a detector. */
    private volatile State state;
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
    private byte[] rgb;
    private int width;
    private int height;
    private Slot current;
    private boolean currentRgb;
    private boolean currentGrey;

    // Worker only.
    private Detector detector;
    private LabelMap labels;
    private int failures;
    private final int[] featureFailures = new int[FeatureId.values().length];
    private final Detection[] raw = Detection.array(MAX_RAW);
    private final PostProcess post = new PostProcess();
    private final Arbiter arbiter = new Arbiter();
    private final Sight sight = new Sight();

    /** @param features new objects for this engine only */
    Engine(Executor worker, LongSupplier clock, Listener listener, List<Feature> features) {
        this.worker = worker;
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
        worker.execute(() -> load(labels, opener));
    }

    State state() {
        return state;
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
            all[i] = new Slot(c.copy());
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
        for (Slot s : all) s.watch.resultLimit(keepMs(all.length));
        slots = all;
        if (state == State.READY) {
            for (Slot s : all) s.watch.ready(clock.getAsLong());
        }
        if (gone.isEmpty()) return;
        for (Slot s : gone) {
            if (find(all, s.config.id) == null) turns.remove(s.config.id);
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

    private StallWatch.State flow(Slot s) {
        StallWatch.State now = s.watch.check(clock.getAsLong(), state != null);
        return now != StallWatch.State.NO_FRAMES && s.frozen.frozen() ? StallWatch.State.FROZEN : now;
    }

    private static long keepMs(int sources) {
        return Math.min(MAX_RESULT_MS, StallWatch.LIMIT_MS * Math.max(1, sources));
    }

    private static Slot find(Slot[] all, String id) {
        for (Slot s : all) {
            if (s.config.id.equals(id)) return s;
        }
        return null;
    }

    // --- Pictures.

    /** Source thread. @return false when the picture was dropped */
    boolean offer(String id, RawFrame frame) {
        Slot s = find(slots, id);
        if (closed || s == null) return false;
        long now = clock.getAsLong();
        s.watch.frame(now);
        boolean ready = state == State.READY;
        boolean grey = plain;
        if (!ready && !grey) return false;
        turns.offered(id, now); // Also while busy, otherwise one source could always come first.
        if (!busy.compareAndSet(false, true)) return false;
        if (!turns.due(id, now)) {
            busy.set(false);
            return false;
        }
        try {
            if (ready) frame.rgb(rgb, width, height);
            if (grey) frame.grey(this.grey, Sight.GREY_W, Sight.GREY_H);
            currentGrey = grey;
            current = s;
            currentRgb = ready;
            worker.execute(step);
            return true;
        } catch (RejectedExecutionException e) {
            return false; // Closed in this moment.
        } catch (RuntimeException e) {
            busy.set(false);
            listener.onFault("frame", e);
            return false;
        }
    }

    /** About four times a second: for the features without pictures, and to end old alerts. */
    void tick() {
        if (closed || !ticking.compareAndSet(false, true)) return;
        worker.execute(tick);
    }

    /** The detector is closed on the worker after its current picture. */
    void close() {
        closed = true;
        for (Slot s : slots) s.scene.clear();
        worker.execute(() -> {
            Detector d = detector;
            detector = null;
            closeQuietly(d);
        });
    }

    // --- Worker.

    private void load(LabelMap labels, Opener opener) {
        if (closed) return;
        try {
            detector = opener.open();
            int w = detector.inputWidth();
            int h = detector.inputHeight();
            if (w < 1 || h < 1 || w > MAX_SIDE || h > MAX_SIDE) throw new DetectorException("input size");
            rgb = new byte[w * h * 3];
            width = w;
            height = h;
            this.labels = labels;
            state = State.READY;
            for (Slot s : slots) s.watch.ready(clock.getAsLong());
        } catch (DetectorException | RuntimeException | LinkageError | OutOfMemoryError e) {
            fail(e);
        }
        listener.onChange();
    }

    private void step() {
        Slot s = current;
        long start = clock.getAsLong();
        try {
            if (closed || s.gone) return;
            boolean frozen = currentGrey && s.frozen.look(grey, start, motion);
            boolean seen = currentRgb && detector != null && detect(s);
            long now = clock.getAsLong();
            sight.objects = seen ? s.tracker : null;
            sight.grey = currentGrey ? grey : null;
            for (Feature f : features) {
                if (f.onTick()) continue;
                // An old picture says nothing about now; only its own report goes on.
                if (frozen && f.id() != FeatureId.PICTURE_LOST) rest(f, s);
                else if (seen || !f.id().model) look(f, s, now);
            }
            if (closed || s.gone) return;
            if (seen) {
                if (frozen) s.scene.clear();
                else s.scene.fill(s.tracker);
                s.watch.result(now);
            }
            alert(now);
            listener.onChange();
        } finally {
            turns.finished(start, clock.getAsLong());
            busy.set(false);
        }
    }

    private boolean detect(Slot s) {
        try {
            int n = detector.detect(rgb, raw);
            post.run(raw, n, labels, minScore);
            s.tracker.update(post, clock.getAsLong());
            for (int i = 0; i < s.tracker.count; i++) s.tracker.tracks[i].level = AlertLevel.NONE;
            failures = 0;
            return true;
        } catch (DetectorException | RuntimeException | LinkageError | OutOfMemoryError e) {
            if (++failures >= MAX_FAILURES) fail(e);
            else listener.onFault("detect", e);
            return false;
        }
    }

    private void onTick() {
        ticking.set(false);
        if (closed) return;
        long now = clock.getAsLong();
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

    private boolean mayLook(Feature f, Slot s) {
        FeatureId id = f.id();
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
        arbiter.begin(id, s.config.id, now, keepMs(slots.length));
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
