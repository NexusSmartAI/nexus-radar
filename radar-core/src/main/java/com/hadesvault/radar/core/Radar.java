/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraAccessException;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;

import com.hadesvault.radar.core.around.Traffic;
import com.hadesvault.radar.core.around.TrafficSide;
import com.hadesvault.radar.core.car.Attention;
import com.hadesvault.radar.core.car.PlayerProps;
import com.hadesvault.radar.core.car.Situation;
import com.hadesvault.radar.core.car.TurnSignal;
import com.hadesvault.radar.core.detect.AutoDetector;
import com.hadesvault.radar.core.detect.DetectorRuntime;
import com.hadesvault.radar.core.detect.LabelMap;
import com.hadesvault.radar.core.detect.ModelFile;
import com.hadesvault.radar.core.detect.ModelGuard;
import com.hadesvault.radar.core.detect.Tracker;
import com.hadesvault.radar.core.detect.UnsureLog;
import com.hadesvault.radar.core.detect.WayStore;
import com.hadesvault.radar.core.feature.Alert;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.feature.Feature;
import com.hadesvault.radar.core.feature.FeatureGate;
import com.hadesvault.radar.core.feature.FeatureId;
import com.hadesvault.radar.core.feature.FeatureStatus;
import com.hadesvault.radar.core.feature.Features;
import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.feature.Sounder;
import com.hadesvault.radar.core.feature.SpeedSource;
import com.hadesvault.radar.core.recorder.RecorderLink;
import com.hadesvault.radar.core.source.CameraInfo;
import com.hadesvault.radar.core.source.CameraList;
import com.hadesvault.radar.core.source.PictureSink;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.RawFrame;
import com.hadesvault.radar.core.source.Reversing;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.core.source.SourceHub;
import com.hadesvault.radar.core.source.SourceState;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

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
    /** The surfaces do not draw more often, and each time costs the main thread some work. */
    private static final long PUBLISH_MS = 60;
    /** Version 0.5.0 kept there what it had learned about the turn signal. Nothing reads it any more. */
    private static final String OLD_CAR = "radar_car";
    /** An app that has just found the country is heard after so long. */
    private static final long TRAFFIC_MS = 30_000;
    private static Radar one;

    private final Context context;
    private final Base base;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final RadarSettings settings;
    private final ModelGuard guard;
    private final SourceHub hub;
    private final SpeedSource speed;
    private final TurnSignal signal;
    private final Sounder sounder;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final List<PictureSink> sinks = new CopyOnWriteArrayList<>();
    private final StatsWriter numbers;
    /** Only in an app that collects moments for the training, and only while it wants them; null in all others. */
    private final StatsFile unsureFile;
    private final Runnable tick = this::onTick;
    private final Runnable publish = this::publish;

    private volatile boolean running;
    /** Only for the set-up; null while nothing is set up. */
    private List<SourceConfig> trial;
    private List<SourceConfig> open = Collections.emptyList();
    private List<Feature> features = Features.create();
    private volatile Engine engine;
    private ExecutorService worker;
    /** Only for the detector, so that a slow look holds up nothing else. */
    private ScheduledExecutorService looker;
    /** Grows with every engine, so that late background answers are ignored. */
    private int round;
    private ModelFile.Status model;
    /** Its model has classes for things that stand low in the way. */
    private boolean lowThings;
    private Motion motion = Motion.UNKNOWN;
    private Attention attention = Attention.NONE;
    /** What the app around Radar says, and when it was asked. */
    private Traffic told = Traffic.UNKNOWN;
    private long toldMs = -TRAFFIC_MS;
    private String watched;
    private volatile long publishedMs;
    private final Outage outage = new Outage();
    private final PowerManager power;
    /** Time of the newest picture of any source, and of the last one that was not frozen. */
    private volatile long pictureMs = Long.MIN_VALUE / 2;
    private long goodMs = Long.MIN_VALUE / 2;
    /** When the detection has surely watched a side the last time. */
    private long watchedMs = Long.MIN_VALUE / 2;

    private Radar(Context app) {
        context = app;
        base = Base.of(app);
        settings = SettingsStore.read(app);
        power = app.getSystemService(PowerManager.class);
        numbers = new StatsWriter(app);
        unsureFile = app.getResources().getBoolean(R.bool.radar_notes_unsure)
                ? new StatsFile(new File(app.getFilesDir(), "radar"), "unsure.jsonl", StatsFile.MAX_BYTES, "unsure.on") : null;
        guard = new ModelGuard(new File(app.getFilesDir(), "radar_model_trial"));
        app.registerComponentCallbacks(new MemoryCare.Ear());
        sounder = new Sounder(t -> base.report("tone", t));
        base.io(() -> app.deleteSharedPreferences(OLD_CAR));
        signal = new TurnSignal(PlayerProps::get);
        speed = new SpeedSource(app, kmh -> setMotion(motion.withSpeed(kmh)), (bearing, takenMs) -> {
            // The filtered speed has come just before. Unlike setMotion, this comes with each answer.
            if (engine != null) engine.gps(motion.kmh, bearing, takenMs);
        });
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

            @Override
            public boolean wants(String id, long takenMs) {
                Engine e = engine;
                return e != null && e.wants(id, takenMs);
            }

            @Override
            public void onWanted(String id, RawFrame frame) {
                Engine e = engine;
                if (e != null) e.again(id, frame);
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
     * @param tapped false for "start with the car": then no camera is opened while the car drives backwards or another app
     *               uses one, unless the player says for some seconds that the car does not drive backwards
     * @param justStarted the player too, so its recorder may still need some time
     * @param car    says whether the car drives backwards; main thread
     */
    public void start(boolean tapped, boolean justStarted, Supplier<Reversing> car) {
        if (running) return;
        running = true;
        hub.car(car);
        hub.forgetErrors();
        if (!tapped) hub.startsAlone();
        speed.start();
        numbers.begin();
        outage.begin(SystemClock.elapsedRealtime(), justStarted);
        restart();
    }

    /** Closes all sources before it returns. */
    public void stop() {
        if (!running) return;
        running = false;
        outage.end();
        numbers.end(hub.hiddenAgeMs());
        speed.stop();
        signal.stop();
        attention = Attention.NONE;
        restart();
        setMotion(Motion.UNKNOWN); // Last, because it can change which cameras are open.
        sounder.release();
    }

    public boolean running() {
        return running;
    }

    /** Which views matter most now, by the signals of the car. For the plan of the detector. */
    public Attention attention() {
        return attention;
    }

    /**
     * Opens only this source, to show it while the user sets it up. Works also while Radar is stopped, but only while a
     * screen of the app is visible. Call it again after each change. Sinks get the pictures; features and alerts rest.
     */
    public void beginSetUp(SourceConfig source) {
        beginSetUp(Collections.singletonList(source));
    }

    /** The same for several sources that are looked at side by side. */
    public void beginSetUp(List<SourceConfig> sources) {
        boolean first = trial == null;
        List<SourceConfig> next = new ArrayList<>(sources.size());
        for (SourceConfig s : sources) {
            boolean known = false;
            if (!first) for (SourceConfig t : trial) known |= t.id.equals(s.id);
            if (!known) hub.forgetError(s.id);
            SourceConfig c = s.copy();
            c.clean();
            next.add(c);
        }
        trial = next;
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

    /** @param cameraId the camera that the app around Radar shows itself, or null. Two different ones can run side by side. */
    public void ownCamera(String cameraId) {
        hub.ownCamera(cameraId);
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

    /** Main thread. @param sourceId the view that stands large on the screen, or null; it is looked at more often */
    public void watched(String sourceId) {
        watched = sourceId;
        if (engine != null) engine.watched(sourceId);
    }

    public RadarState state() {
        Engine e = engine;
        Alert alert = e == null ? Alert.NONE : e.alert();
        // As long as nobody has looked at the model, the detection is not missing. It is starting.
        Engine.State detector = e == null ? null : model == null && trial == null ? Engine.State.LOADING : e.state();
        List<SourceView> views = new ArrayList<>(open.size());
        List<String> live = new ArrayList<>(open.size());
        boolean tooSlow = false;
        for (SourceConfig c : open) {
            if (e == null) break;
            SourceState s = e.sourceState(c.id);
            boolean waits = s == SourceState.NOT_RECORDING || s == SourceState.NO_STICK;
            if (waits && running && outage.early()) s = SourceState.OPENING;
            StallWatch.State flow = e.flow(c.id);
            Banner banner = Banner.of(s, detector, flow, c.id.equals(alert.sourceId) ? alert.level : Alert.NONE.level);
            if (c.isRecorder() && running && trial == null && !outage.early()) banner = banner.because(RecorderLink.cause());
            SourceView v = new SourceView(c, s, flow, banner, e.scene(c.id), e.road(c.id), e.answeredMs(c.id));
            views.add(v);
            tooSlow |= flow == StallWatch.State.TOO_SLOW || flow == StallWatch.State.SELDOM;
            if (v.live()) live.add(c.id);
        }
        return new RadarState(running, trial != null, views, model, alert, statuses(e, detector, live, tooSlow), motion,
                hub.otherApp() || running && hub.reversing(), !settings.muted && sounder.failed(), settings.confirmed().isEmpty(),
                outage.state(), e == null || trial != null ? null : e.around(), running && backwards());
    }

    private Map<FeatureId, FeatureStatus> statuses(Engine e, Engine.State detector, List<String> live,
            boolean tooSlow) {
        FeatureGate.Facts f = new FeatureGate.Facts();
        f.running = running && trial == null && e != null;
        f.noModel = DetectorRuntime.installed() == null || model != null && model != ModelFile.Status.READY;
        f.noLowThings = !lowThings;
        f.modelLoading = detector == null || detector == Engine.State.LOADING;
        f.modelFailed = detector == Engine.State.FAILED;
        f.modelOff = detector == Engine.State.SWITCHED_OFF;
        f.modelTooSlow = tooSlow;
        f.motion = motion;
        f.places = settings.metres == RadarSettings.METRES_YES;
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
            // The detector first: its last answer still goes to the worker.
            looker.shutdown();
            worker.shutdown();
            looker = null;
            worker = null;
        }
        if (!running && trial == null) {
            open = Collections.emptyList();
            hub.apply(open);
            publishSoon();
            return;
        }
        worker = Executors.newSingleThreadExecutor(
                thread("radar", Process.THREAD_PRIORITY_DEFAULT + Process.THREAD_PRIORITY_LESS_FAVORABLE));
        ScheduledExecutorService look = looker = Executors.newSingleThreadScheduledExecutor(
                thread("radar-look", Process.THREAD_PRIORITY_BACKGROUND + Process.THREAD_PRIORITY_MORE_FAVORABLE));
        features = Features.create();
        Engine next = new Engine(worker, look, (ms, work) -> look.schedule(work, ms, TimeUnit.MILLISECONDS), Runtime.getRuntime().availableProcessors(),
                SystemClock::elapsedRealtime, Process::getElapsedCpuTime, new Engine.Listener() {
            @Override
            public void onChange() {
                publishSoon();
            }

            @Override
            public void onFault(String tag, Throwable t) {
                base.report(tag, t);
                if (tag.equals("step")) Stats.get().stepFault();
                else Stats.get().event("fault: " + tag);
            }

            /** Views that have had their first answer. Worker thread. */
            private final Set<String> answered = new HashSet<>();

            @Override
            public void onLook(SourceConfig view, String way, long runMs, long takenMs, long now) {
                // Milliseconds since the start of the player: how long the driver was without this side.
                if (running && answered.add(view.id)) Stats.get().event("first_answer_" + view.id + "_" + now);
                Stats.get().way(way);
                Stats.get().answer(view.id, runMs, takenMs, now);
            }

            @Override
            public void onTimes(SourceConfig view, long ageMs, long waitMs, long idleMs, long afterMs, long gapMs) {
                Stats.get().times(view.id, ageMs, waitMs, idleMs, afterMs, gapMs);
            }

            @Override
            public void onGrey(SourceConfig view, long gapMs) {
                Stats.get().grey(view.id, gapMs);
            }

            @Override
            public void onLost() {
                Stats.get().lost();
            }

            @Override
            public void onWatched(SourceConfig view, boolean watched, long passedMs) {
                if (!watched) Stats.get().unwatched(view.id, passedMs);
            }

            @Override
            public void onSituation(Situation now, long passedMs) {
                Stats.get().situation(now, passedMs);
            }

            @Override
            public void onStands(boolean pictures, boolean gps, long passedMs) {
                Stats.get().stands(pictures, gps, passedMs);
            }

            private final UnsureLog unsure = unsureFile == null ? null : new UnsureLog(Radar.this::noteUnsure);

            @Override
            public void onTracks(SourceConfig view, Tracker things, LabelMap labels, long placedMs, long now) {
                // The moments are looked up in the videos of the recorder.
                if (unsure == null || !view.isRecorder()) return;
                long hidden = hub.hiddenAgeMs();
                unsure.look(view.id, things, labels, System.currentTimeMillis() - (now - placedMs) - Math.max(0, hidden),
                        hidden >= 0, motion.kmh, now);
            }

            @Override
            public void onRoad(long runMs) {
                Stats.get().road(runMs);
            }
        }, trial == null ? features : Collections.<Feature>emptyList());
        next.motion(motion);
        next.watched(watched);
        next.watchPictures();
        engine = next;
        tune();
        // Sources that stay open do not tell their state again, so close them all first.
        hub.apply(Collections.emptyList());
        applySources();
        if (trial == null) loadModel(next);
        onTick();
    }

    /** Worker thread. */
    private void noteUnsure(String line) {
        base.io(() -> {
            try {
                unsureFile.add(line);
            } catch (IOException e) {
                base.report("unsure", e);
            }
        });
    }

    private static ThreadFactory thread(String name, int priority) {
        return work -> new Thread(() -> {
            Process.setThreadPriority(priority);
            work.run();
        }, name);
    }

    private void loadModel(Engine to) {
        int now = round;
        base.io(() -> {
            DetectorRuntime runtime = DetectorRuntime.installed();
            ModelFile file = ModelFile.inspect(context.getAssets()::open, runtime == null ? null : runtime.name());
            WayStore ways = new WayStore(new File(context.getFilesDir(), "radar_ways.txt"), version() + " " + file.mark);
            boolean off = ways.detectionEndedTheApp(guard);
            main.post(() -> {
                if (now != round) return;
                model = file.status;
                lowThings = file.labels != null && file.labels.knowsLowThings;
                if (off && file.status == ModelFile.Status.READY) {
                    base.report("detector_ended_app", null);
                    to.switchedOff();
                } else if (runtime != null && file.status == ModelFile.Status.READY) {
                    to.detector(file.labels, () -> AutoDetector.open(guard, ways,
                            Runtime.getRuntime().availableProcessors(), to.firstWidth(), to.firstHeight(), SystemClock::elapsedRealtime,
                            (way, w, h) -> runtime.open(context.getAssets()::open, file, way, w, h)));
                }
                publishSoon();
            });
        });
    }

    /** After an update of the app the library can be another one. */
    private String version() {
        try {
            return String.valueOf(context.getPackageManager().getPackageInfo(context.getPackageName(), 0).lastUpdateTime);
        } catch (PackageManager.NameNotFoundException e) {
            return "0";
        }
    }

    private void tune() {
        Set<FeatureId> on = EnumSet.noneOf(FeatureId.class);
        for (FeatureId f : FeatureId.values()) {
            if (settings.isOn(f)) on.add(f);
        }
        engine.tune(settings.minScore(), on);
        engine.traffic(settings.traffic(told));
        engine.metres(settings.metres == RadarSettings.METRES_YES);
    }

    private void applySources() {
        if (engine == null) return;
        open = trial != null ? new ArrayList<>(trial) : settings.confirmed();
        Stats.get().source(kinds(open));
        // First the engine: the hub tells the state of new sources during the call.
        engine.sources(open);
        hub.apply(open);
        publishSoon();
    }

    private static String kinds(List<SourceConfig> all) {
        Set<String> out = new TreeSet<>();
        for (SourceConfig c : all) out.add(c.isRecorder() ? "recorder" : c.isCamera() ? "camera" : "screen");
        return String.join("+", out);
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
        pictureMs = SystemClock.elapsedRealtime();
        Engine e = engine;
        // Small live pictures come first, then the detection, then the big ones.
        for (PictureSink s : sinks) if (!s.last()) hand(s, id, frame);
        if (e != null) e.offer(id, frame);
        for (PictureSink s : sinks) if (s.last()) hand(s, id, frame);
    }

    private void hand(PictureSink s, String id, RawFrame frame) {
        try {
            s.onPicture(id, frame);
        } catch (RuntimeException t) {
            base.report("sink", t);
        }
    }

    /** Finds a stall also when no event comes any more. */
    private void onTick() {
        main.removeCallbacks(tick);
        if (engine == null) return;
        if (running) lookAtCar();
        if (running) lookForOutage();
        if (running) askForTraffic();
        engine.attention(attention);
        engine.reversing(running && hub.reversing());
        engine.strained(hub.strained());
        engine.tick();
        if (running) numbers.tick(hub.hiddenAgeMs());
        publish();
        main.postDelayed(tick, TICK_MS);
    }

    /** On which side one drives here. The file belongs to the app around Radar, which can find out later than Radar starts. */
    private void askForTraffic() {
        long now = SystemClock.elapsedRealtime();
        if (settings.traffic != RadarSettings.TRAFFIC_AUTO || now - toldMs < TRAFFIC_MS) return;
        toldMs = now;
        readTraffic(null);
    }

    /** For a page that shows it while Radar does not run. Main thread. @param then main thread, after it was read */
    public void readTraffic(Runnable then) {
        base.io(() -> {
            Traffic side = TrafficSide.told(context);
            main.post(() -> {
                boolean fresh = side != told;
                told = side;
                if (fresh && engine != null) engine.traffic(settings.traffic(told));
                if (then != null) then.run();
            });
        });
    }

    /** What the owner says, or the app around Radar as far as it was read, see {@link #readTraffic}. Main thread. */
    public Traffic traffic() {
        return settings.traffic(told);
    }

    /** Reads two or three system properties, and only while Radar runs. */
    private void lookAtCar() {
        Attention now = Attention.of(signal.look(SystemClock.elapsedRealtime()), backwards());
        if (!now.equals(attention)) attention = now;
    }

    /** For the one sign and the one sound when no side is watched, whatever the pictures come from. */
    private void lookForOutage() {
        if (trial != null || open.isEmpty()) {
            outage.end();
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (engine.pictures()) goodMs = pictureMs;
        // An app without a detector only shows pictures, and says so. There is nothing that could stop.
        if (engine.watches() || model != null && model != ModelFile.Status.READY) watchedMs = now;
        // The sources have changed while Radar runs. That is a tap in the settings.
        if (!outage.watches()) outage.begin(now, false);
        long lasted = outage.lasts(now);
        Outage.State before = outage.state();
        Alert alert = engine.alert();
        boolean rung = alert.feature == FeatureId.PICTURE_LOST && alert.level.compareTo(AlertLevel.WARNING) >= 0;
        List<SourceState> states = new ArrayList<>(open.size());
        for (SourceConfig c : open) states.add(engine.sourceState(c.id));
        boolean sound = outage.look(now, goodMs, watchedMs, motion.moving(), power == null || power.isInteractive(),
                rung || Outage.away(states));
        Outage.State is = outage.state();
        if (is != before && is.out()) Stats.get().event(is == Outage.State.NO_PICTURES ? "no_pictures" : "not_watched");
        else if (before.out() && is == Outage.State.NONE) {
            Stats.get().event((before == Outage.State.NO_PICTURES ? "pictures" : "watched") + "_again_after_" + lasted / 1000 + "_s");
        }
        if (sound && !settings.muted) sounder.outage();
    }

    /** Said by the player or by the driver. */
    private boolean backwards() {
        return motion.choice == Motion.Choice.REVERSING || hub.reversing();
    }

    private void publishSoon() {
        main.removeCallbacks(publish);
        main.postDelayed(publish, Math.max(0, publishedMs + PUBLISH_MS - SystemClock.elapsedRealtime()));
    }

    private void publish() {
        main.removeCallbacks(publish);
        publishedMs = SystemClock.elapsedRealtime();
        if (engine != null && !settings.muted) sounder.play(engine.takeTone());
        else if (engine != null) engine.takeTone(); // A tone from before must not come after unmuting.
        if (listeners.isEmpty()) return;
        RadarState state = state();
        for (Listener l : listeners) l.onRadar(state);
    }
}
