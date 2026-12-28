/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import android.content.Context;
import android.content.Intent;
import android.hardware.camera2.CameraAccessException;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

import com.hadesvault.radar.core.detect.DetectorRuntime;
import com.hadesvault.radar.core.detect.GuardedDetector;
import com.hadesvault.radar.core.detect.ModelFile;
import com.hadesvault.radar.core.detect.ModelGuard;
import com.hadesvault.radar.core.feature.Alert;
import com.hadesvault.radar.core.feature.Feature;
import com.hadesvault.radar.core.feature.FeatureGate;
import com.hadesvault.radar.core.feature.FeatureId;
import com.hadesvault.radar.core.feature.FeatureStatus;
import com.hadesvault.radar.core.feature.Features;
import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.feature.Sounder;
import com.hadesvault.radar.core.feature.SpeedSource;
import com.hadesvault.radar.core.source.CameraInfo;
import com.hadesvault.radar.core.source.CameraList;
import com.hadesvault.radar.core.source.PictureSink;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.RawFrame;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.core.source.SourceHub;
import com.hadesvault.radar.core.source.SourceState;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * The one shared engine of the process. App screens, widget, live panel and floating window all use this object, so the
 * cameras are never opened twice. Main thread only, except where a comment says otherwise.
 */
public final class Radar {
    public interface Listener {
        /** Main thread, after each change and at least about four times a second while something is open. */
        void onRadar(RadarState state);
    }

    private static final long TICK_MS = 250;
    private static Radar one;

    private final Context context;
    private final Base base;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final RadarSettings settings;
    private final ModelGuard guard;
    private final SourceHub hub;
    private final SpeedSource speed;
    private final Sounder sounder;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final List<PictureSink> sinks = new CopyOnWriteArrayList<>();
    private final Runnable tick = this::onTick;
    private final Runnable publish = this::publish;

    private boolean running;
    private SourceConfig trial;
    private List<SourceConfig> open = Collections.emptyList();
    private List<Feature> features = Features.create();
    private volatile Engine engine;
    private ExecutorService worker;
    /** Grows with every engine, so that late background answers are ignored. */
    private int round;
    private ModelFile.Status model;
    private Motion motion = Motion.UNKNOWN;

    private Radar(Context app) {
        context = app;
        base = Base.of(app);
        settings = SettingsStore.read(app);
        guard = new ModelGuard(new File(app.getFilesDir(), "radar_model_trial"));
        sounder = new Sounder(t -> base.report("tone", t));
        speed = new SpeedSource(app, kmh -> setMotion(motion.withSpeed(kmh)));
        hub = new SourceHub(app, new SourceHub.Listener() {
            @Override
            public void onSource(String id, SourceState state) {
                if (engine != null) engine.state(id, state);
                publishSoon();
            }

            @Override
            public void onFrame(String id, RawFrame frame) {
                Radar.this.onFrame(id, frame);
            }
        });
    }

    /** Main thread. */
    public static Radar get(Context c) {
        if (one == null) one = new Radar(c.getApplicationContext());
        return one;
    }

    // --- Start and stop

    /**
     * Only for a foreground service that is visible to the user, after a tap or "start with the car". Sources that ended
     * with an error are tried again.
     *
     * @param tapped false for "start with the car": then no camera is opened while another app uses one
     */
    public void start(boolean tapped) {
        if (running) return;
        running = true;
        hub.forgetErrors();
        if (!tapped) hub.startsAlone();
        speed.start();
        restart();
    }

    /** Closes all sources before it returns. */
    public void stop() {
        if (!running) return;
        running = false;
        speed.stop();
        restart();
        setMotion(Motion.UNKNOWN); // Last, because it can change which cameras are open.
        sounder.release();
    }

    public boolean running() {
        return running;
    }

    /**
     * Opens only this source, to show it while the user sets it up. Works also while Radar is stopped, but only while a
     * screen of the app is visible. Call it again after each change. Sinks get the pictures; features and alerts rest.
     */
    public void beginSetUp(SourceConfig source) {
        boolean first = trial == null;
        if (first || !trial.id.equals(source.id)) hub.forgetError(source.id);
        trial = source.copy();
        trial.clean();
        if (first) restart();
        else applySources();
    }

    /** Goes back to what was before. */
    public void endSetUp() {
        if (trial == null) return;
        trial = null;
        restart();
    }

    /** Opens a source again after an error, and a failed or switched off detector too. Only after a tap by the user. */
    public void retry(String sourceId) {
        boolean off = engine != null && engine.state() == Engine.State.SWITCHED_OFF;
        if (off) base.io(guard::end); // Before the check of the restart, which uses the same thread.
        if (engine != null && (off || engine.state() == Engine.State.FAILED || !engine.broken().isEmpty())) {
            hub.forgetError(sourceId);
            restart();
        } else {
            hub.retry(sourceId);
        }
    }

    /** Hands over the answer to Android's screen capture question, see {@link SourceHub#screenAllowed}. */
    public void screenAllowed(int resultCode, Intent data) {
        hub.screenAllowed(resultCode, data);
    }

    /** In the set-up of a screen part: how its fixed place looks, see {@link SourceHub#anchor}. */
    public String anchor(String sourceId) {
        return hub.anchor(sourceId);
    }

    // --- Settings

    /** The one settings object. After a change call {@link #save()}. */
    public RadarSettings settings() {
        return settings;
    }

    /** Writes the settings and uses them at once. */
    public void save() {
        SettingsStore.write(context, settings);
        if (engine != null) tune();
        if (trial == null) applySources();
        publishSoon();
    }

    /** What the driver says about the car's movement; it is not saved. */
    public void choose(Motion.Choice choice) {
        setMotion(motion.withChoice(choice));
    }

    // --- Watching

    /** Calls the listener soon with the present state. */
    public void listen(Listener l) {
        if (!listeners.contains(l)) listeners.add(l);
        publishSoon();
    }

    public void unlisten(Listener l) {
        listeners.remove(l);
    }

    /** The sink gets the pictures of all open sources until it is removed. It does not open anything by itself. */
    public void addSink(PictureSink s) {
        if (!sinks.contains(s)) sinks.add(s);
    }

    /** One more picture can be on its way. */
    public void removeSink(PictureSink s) {
        sinks.remove(s);
    }

    public RadarState state() {
        Engine e = engine;
        Alert alert = e == null ? Alert.NONE : e.alert();
        Engine.State detector = e == null ? null : e.state();
        List<SourceView> views = new ArrayList<>(open.size());
        List<String> live = new ArrayList<>(open.size());
        boolean tooSlow = false;
        for (SourceConfig c : open) {
            if (e == null) break;
            SourceState s = e.sourceState(c.id);
            StallWatch.State flow = e.flow(c.id);
            Banner banner = Banner.of(s, detector, flow, c.id.equals(alert.sourceId) ? alert.level : Alert.NONE.level);
            SourceView v = new SourceView(c, s, flow, banner, e.scene(c.id));
            views.add(v);
            tooSlow |= flow == StallWatch.State.TOO_SLOW;
            if (v.live()) live.add(c.id);
        }
        return new RadarState(running, trial != null, views, model, alert, statuses(e, detector, live, tooSlow), motion,
                hub.otherApp(), !settings.muted && sounder.failed(), settings.confirmed().isEmpty());
    }

    private Map<FeatureId, FeatureStatus> statuses(Engine e, Engine.State detector, List<String> live,
            boolean tooSlow) {
        FeatureGate.Facts f = new FeatureGate.Facts();
        f.running = running && trial == null && e != null;
        f.noModel = DetectorRuntime.installed() == null || model != null && model != ModelFile.Status.READY;
        f.modelLoading = detector == null || detector == Engine.State.LOADING;
        f.modelFailed = detector == Engine.State.FAILED;
        f.modelOff = detector == Engine.State.SWITCHED_OFF;
        f.modelTooSlow = tooSlow;
        f.motion = motion;
        f.sources = settings.sources();
        f.live = live;
        Map<FeatureId, FeatureStatus> out = new EnumMap<>(FeatureId.class);
        for (FeatureId id : FeatureId.values()) {
            Feature found = null;
            for (Feature x : features) {
                if (x.id() == id) found = x;
            }
            out.put(id, FeatureGate.status(id, found, settings.isOn(id), e != null && e.broken().contains(id), f));
        }
        return out;
    }

    /** The cameras Android gives to this app; null when the list cannot be read. The answer comes on the main thread. */
    public void cameras(Consumer<List<CameraInfo>> answer) {
        base.io(() -> {
            List<CameraInfo> found = null;
            try {
                found = CameraList.read(context);
            } catch (CameraAccessException | RuntimeException e) {
                base.report("camera_list", e);
            }
            List<CameraInfo> result = found;
            main.post(() -> answer.accept(result));
        });
    }

    // --- Inside

    private void restart() {
        round++;
        main.removeCallbacks(tick);
        Engine old = engine;
        engine = null;
        if (old != null) {
            old.close();
            worker.shutdown();
            worker = null;
        }
        if (!running && trial == null) {
            open = Collections.emptyList();
            hub.apply(open);
            publishSoon();
            return;
        }
        worker = Executors.newSingleThreadExecutor(work -> new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND + Process.THREAD_PRIORITY_MORE_FAVORABLE);
            work.run();
        }, "radar"));
        features = Features.create();
        Engine next = new Engine(worker, SystemClock::elapsedRealtime, new Engine.Listener() {
            @Override
            public void onChange() {
                publishSoon();
            }

            @Override
            public void onFault(String tag, Throwable t) {
                base.report(tag, t);
            }
        }, trial == null ? features : Collections.<Feature>emptyList());
        next.motion(motion);
        next.watchPictures();
        engine = next;
        tune();
        // Sources that stay open do not tell their state again, so close them all first.
        hub.apply(Collections.emptyList());
        applySources();
        if (trial == null) loadModel(next);
        onTick();
    }

    private void loadModel(Engine to) {
        int now = round;
        base.io(() -> {
            DetectorRuntime runtime = DetectorRuntime.installed();
            ModelFile file = ModelFile.inspect(context.getAssets()::open, runtime == null ? null : runtime.name());
            boolean off = guard.wasCutOff();
            main.post(() -> {
                if (now != round) return;
                model = file.status;
                if (off && file.status == ModelFile.Status.READY) {
                    base.report("detector_ended_app", null);
                    to.switchedOff();
                } else if (runtime != null && file.status == ModelFile.Status.READY) {
                    to.detector(file.labels, () -> GuardedDetector.open(guard, () -> runtime.open(context.getAssets()::open, file)));
                }
                publishSoon();
            });
        });
    }

    private void tune() {
        Set<FeatureId> on = EnumSet.noneOf(FeatureId.class);
        for (FeatureId f : FeatureId.values()) {
            if (settings.isOn(f)) on.add(f);
        }
        engine.tune(settings.minScore(), on);
    }

    private void applySources() {
        if (engine == null) return;
        open = trial != null ? Collections.singletonList(trial.copy()) : settings.confirmed();
        // First the engine: the hub tells the state of new sources during the call.
        engine.sources(open);
        hub.apply(open);
        publishSoon();
    }

    private void setMotion(Motion m) {
        if (m.choice != motion.choice) {
            hub.prefer(m.choice == Motion.Choice.REVERSING ? EnumSet.of(Place.REAR) : EnumSet.noneOf(Place.class));
        }
        motion = m;
        if (engine != null) engine.motion(m);
        publishSoon();
    }

    /** Source threads. */
    private void onFrame(String id, RawFrame frame) {
        Engine e = engine;
        // The live picture comes first; the detection takes what is left.
        for (PictureSink s : sinks) {
            try {
                s.onPicture(id, frame);
            } catch (RuntimeException t) {
                base.report("sink", t);
            }
        }
        if (e != null) e.offer(id, frame);
    }

    /** Finds a stall also when no event comes any more. */
    private void onTick() {
        main.removeCallbacks(tick);
        if (engine == null) return;
        engine.tick();
        publish();
        main.postDelayed(tick, TICK_MS);
    }

    private void publishSoon() {
        main.removeCallbacks(publish);
        main.post(publish);
    }

    private void publish() {
        main.removeCallbacks(publish);
        if (engine != null && !settings.muted) sounder.play(engine.takeTone());
        else if (engine != null) engine.takeTone(); // A tone from before must not come after unmuting.
        if (listeners.isEmpty()) return;
        RadarState state = state();
        for (Listener l : listeners) l.onRadar(state);
    }
}
