/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraManager;
import android.hardware.display.DisplayManager;
import android.media.Image;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Display;

import com.hadesvault.radar.core.Base;
import com.hadesvault.radar.core.Stats;
import com.hadesvault.radar.core.recorder.RecorderLink;
import com.hadesvault.radar.core.recorder.RecorderPicture;
import com.hadesvault.radar.core.recorder.ViewFrame;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.function.Supplier;

/**
 * Opens and closes the sources, each one only once for the whole app. Main thread only, except for the frames.
 * {@link CameraPlan} decides which cameras are open; this class does it. All screen parts share one screen capture, and all
 * views of the recorder one {@link RecorderLink}, or one for each camera when it writes a video for each.
 */
public final class SourceHub {
    public interface Listener {
        /** Main thread. */
        void onSource(String id, SourceState state);

        /** Thread of the source; several sources can call at the same time. */
        void onFrame(String id, RawFrame frame);

        /** Whether a picture of this source is needed now although the last ones have cost much. Thread of the source. */
        default boolean wants(String id, long takenMs) {
            return false;
        }

        /** After {@link #wants}: a picture that {@link #onFrame} has already had, but not everybody who waits for it. Thread of the source. */
        default void onWanted(String id, RawFrame frame) {
        }
    }

    private static final long BEAT_MS = 500;
    private static final int BEATS_PER_METER = 10;
    /** Until Android has taken an unplugged camera off its list. */
    private static final long UNPLUG_MS = 1000;

    private static final class Entry {
        volatile SourceConfig config;
        SourceState state;
        final FrameGate gate;
        /** Views of the recorder. A new thread of the recorder gets a new one. */
        volatile ViewFrame view;
        // Cameras.
        CameraLink link;
        /** Grows with each opening and closing, so that late answers are ignored. */
        int use;
        // Screen parts; screen thread only.
        PartFrame part;
        PartWatch watch;
        final AnchorWatch anchor = new AnchorWatch();
        byte[] sample;
        PartWatch.State seen;
        int capture;

        Entry(SourceConfig config) {
            this.config = config;
            gate = new FrameGate(config.isRecorder());
            if (config.isRecorder()) view = new ViewFrame(config);
        }
    }

    /** Main thread only. */
    private static final class Recorder {
        RecorderLink link;
        SourceState state = SourceState.OPENING;
    }

    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, Entry> entries = new HashMap<>();
    private final Map<String, CameraInfo> infos = new HashMap<>();
    private final CameraPlan plan = new CameraPlan(new CameraPlan.Act() {
        @Override
        public void open(String id) {
            Entry e = entries.get(id);
            if (e != null) openCamera(e);
        }

        @Override
        public void close(String id) {
            Entry e = entries.get(id);
            if (e != null) closeCamera(e);
        }

        @Override
        public void tell(String id, SourceState state) {
            Entry e = entries.get(id);
            if (e == null) return;
            SourceHub.this.tell(e, state);
            CameraInfo info = infos.get(id);
            if ((state == SourceState.LOST || state == SourceState.IN_USE) && info != null
                    && info.side == CameraInfo.Side.EXTERNAL) {
                main.postDelayed(() -> askUnplugged(id, info.id), UNPLUG_MS);
            }
        }
    });
    private Supplier<Reversing> car = () -> Reversing.UNKNOWN;
    private volatile int displayTurn;
    private boolean watchesDisplay;
    private boolean watchesCameras;
    private int beats;
    private StrainMeter meter;
    private volatile Strain strain = Strain.NONE;
    private ScreenLink screen;
    private boolean screenFailed;
    /** Android has ended the capture. It is not asked for again by itself, so two apps never fight for the screen. */
    private boolean screenTaken;
    private volatile Entry[] parts = {};
    private volatile Entry[] views = {};
    /** By the series of their videos: one, or one for each camera. */
    private final Map<String, Recorder> recorders = new HashMap<>();
    /** Grows with each capture, because what was seen in the last one says nothing about the next. */
    private volatile int capture;

    public SourceHub(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
    }

    private static long now() {
        return SystemClock.elapsedRealtime();
    }

    // --- Wishes

    /**
     * Opens what is new, closes what is not in the list any more, and takes over changed settings. Without any screen part
     * no more pictures of the screen are read at once, and the capture ends right after the present message, so that a
     * restart does not need Android's question again.
     */
    public void apply(List<SourceConfig> wanted) {
        Set<String> ids = new HashSet<>();
        for (SourceConfig c : wanted) ids.add(c.id);
        List<CountDownLatch> closing = new ArrayList<>();
        for (Iterator<Entry> i = entries.values().iterator(); i.hasNext(); ) {
            Entry e = i.next();
            if (ids.contains(e.config.id)) continue;
            i.remove();
            if (!e.config.isCamera()) continue;
            plan.remove(e.config.id, now());
            e.use++;
            if (e.link != null) closing.add(e.link.beginClose());
        }
        CameraLink.await(closing);
        watchDisplay(!wanted.isEmpty());
        // Also when only parts of the screen are used: the floating window makes room for a reversing view.
        watchCameras(!wanted.isEmpty());
        List<Entry> fresh = new ArrayList<>();
        List<Entry> onScreen = new ArrayList<>();
        List<Entry> recorded = new ArrayList<>();
        for (SourceConfig c : wanted) {
            Entry e = entries.get(c.id);
            if (e == null) {
                e = new Entry(c);
                entries.put(c.id, e);
                fresh.add(e);
            } else {
                e.config = c;
                if (e.view != null && !e.view.shows(c)) e.view = new ViewFrame(c);
                plan.place(c.id, c.place);
            }
            if (c.isScreen()) onScreen.add(e);
            if (c.isRecorder()) recorded.add(e);
        }
        parts = onScreen.toArray(new Entry[0]);
        views = recorded.toArray(new Entry[0]);
        for (Entry e : fresh) {
            if (e.config.isCamera()) plan.add(e.config.id, e.config.place, now());
        }
        askCar();
        plan.step(now());
        applyScreen();
        applyRecorder();
        main.removeCallbacks(beat);
        if (!entries.isEmpty()) main.postDelayed(beat, BEAT_MS);
    }

    /** After a tap: closes the source if it is open, forgets its error and opens it again. */
    public void retry(String id) {
        if (id.startsWith(SourceConfig.CAMERA)) {
            infos.remove(id);
            plan.retry(id, now());
        } else if (id.startsWith(SourceConfig.RECORDER)) {
            closeRecorder();
            applyRecorder();
        } else {
            screenFailed = false;
            applyScreen();
        }
    }

    /** After a tap on this source, when it is not open yet. */
    public void forgetError(String id) {
        if (id.startsWith(SourceConfig.CAMERA)) plan.forgetError(id);
        else if (id.startsWith(SourceConfig.SCREEN)) screenFailed = false;
    }

    /** After a tap on "start". Also measures again how many cameras can be open. */
    public void forgetErrors() {
        plan.forgetErrors();
        screenFailed = false;
        screenTaken = false;
    }

    /** After {@link #forgetErrors()}, when Radar starts with the car and not by a tap. */
    public void startsAlone() {
        plan.startsAlone();
    }

    /** The player is hot or short of memory. */
    public boolean strained() {
        return strain != Strain.NONE;
    }

    /** Another app has taken a camera, or uses one since Radar has started. It may be the factory reversing view. */
    public boolean otherApp() {
        return plan.otherApp(now());
    }

    /** Who knows whether the car drives backwards. Asked about twice a second while a source is wanted. */
    public void car(Supplier<Reversing> car) {
        this.car = car;
    }

    /** The car drives backwards now, as far as the player tells it. */
    public boolean reversing() {
        return car.get() == Reversing.YES;
    }

    /** @param cameraId the camera that the app around Radar shows itself, or null; it does not count as another app */
    public void ownCamera(String cameraId) {
        CameraGuard.of(context).host(cameraId);
        plan.own(cameraId == null ? null : sourceId(cameraId), now());
    }

    private void askCar() {
        plan.reversing(car.get(), now());
    }

    /** Views that matter most now, for example the rear while reversing. They stay open while others take turns. */
    public void prefer(Set<Place> places) {
        plan.prefer(places);
        plan.step(now());
    }

    /**
     * The answer to Android's question about screen capture, see {@link ScreenLink#question}. Call it while the foreground
     * service runs, on Android 10 and later with the type mediaProjection. The answer can be used only once.
     */
    public void screenAllowed(int resultCode, Intent data) {
        if (resultCode != Activity.RESULT_OK || data == null || parts.length == 0) return;
        closeScreen();
        screenFailed = false;
        screenTaken = false;
        capture++;
        for (Entry e : parts) e.state = null; // Tells the new state also when it was BLOCKED.
        try {
            screen = new ScreenLink(context, resultCode, data, new ScreenLink.Listener() {
                @Override
                public void onScreenEnded() {
                    screenTaken = true;
                    closeScreen();
                    applyScreen();
                }

                @Override
                public void onScreen(Image image) {
                    SourceHub.this.onScreen(image);
                }
            });
        } catch (RuntimeException e) {
            screenFailed = true;
            Base.of(context).report("screen", e);
        }
        applyScreen();
    }

    /** How the fixed place of this screen part looks, for SourceConfig.anchor; null while it cannot be used. */
    public String anchor(String id) {
        Entry e = entries.get(id);
        return e == null ? null : e.anchor.learned();
    }

    private void tell(Entry e, SourceState state) {
        e.state = state;
        listener.onSource(e.config.id, state);
    }

    // --- Regular work

    /** The plan has time limits and turns that no event announces. Runs only while a source is wanted. */
    private final Runnable beat = this::onBeat;

    private void onBeat() {
        main.postDelayed(beat, BEAT_MS);
        askCar();
        plan.step(now());
        if (beats++ % BEATS_PER_METER != 0) return;
        Base.of(context).io(() -> {
            if (meter == null) meter = new StrainMeter(context);
            Strain s;
            try {
                s = meter.read(now());
            } catch (RuntimeException e) {
                Base.of(context).report("strain", e);
                return;
            }
            if (s == strain) return;
            strain = s;
            main.post(() -> {
                if (strain == Strain.HIGH) plan.cap(1);
                else plan.uncap();
                plan.step(now());
            });
        });
    }

    // --- Cameras

    private static String sourceId(String cameraId) {
        return SourceConfig.CAMERA + cameraId;
    }

    private final CameraManager.AvailabilityCallback availability = new CameraManager.AvailabilityCallback() {
        @Override
        public void onCameraAvailable(String cameraId) {
            if (watchesCameras) plan.free(sourceId(cameraId), now());
        }

        @Override
        public void onCameraUnavailable(String cameraId) {
            if (!watchesCameras) return;
            askCar();
            plan.busy(sourceId(cameraId), now());
        }
    };

    private void watchCameras(boolean on) {
        CameraManager m = context.getSystemService(CameraManager.class);
        if (m == null || on == watchesCameras) return;
        try {
            if (on) {
                plan.watching(now());
                m.registerAvailabilityCallback(availability, main);
            } else {
                m.unregisterAvailabilityCallback(availability);
            }
            watchesCameras = on;
        } catch (RuntimeException e) {
            // Each CameraLink asks again by itself before it opens a camera.
            Base.of(context).report("camera_watch", e);
        }
    }

    private void openCamera(Entry e) {
        int use = ++e.use;
        e.link = null;
        String id = e.config.id;
        CameraInfo known = infos.get(id);
        if (known != null) {
            open(e, known);
            return;
        }
        String cameraId = e.config.cameraId();
        Base.of(context).io(() -> {
            CameraInfo found = null;
            SourceState problem = SourceState.MISSING;
            try {
                for (CameraInfo c : CameraList.read(context)) {
                    if (c.id.equals(cameraId)) found = c;
                }
            } catch (CameraAccessException | RuntimeException t) {
                problem = SourceState.FAILED;
                Base.of(context).report("camera_list", t);
            }
            CameraInfo info = found;
            SourceState state = problem;
            main.post(() -> {
                if (entries.get(id) != e || e.use != use) return;
                if (info == null) {
                    plan.failed(id, state, false, now());
                    return;
                }
                infos.put(id, info);
                open(e, info);
            });
        });
    }

    private void open(Entry e, CameraInfo info) {
        String id = e.config.id;
        int use = e.use;
        if (info.side == CameraInfo.Side.EXTERNAL) plan.external(id);
        boolean front = info.side == CameraInfo.Side.FRONT;
        CameraFrame frame = new CameraFrame();
        boolean[] first = {true}; // Camera thread only.
        e.link = new CameraLink(context, info, image -> {
            if (first[0]) {
                first[0] = false;
                main.post(() -> {
                    if (entries.get(id) == e && e.use == use) plan.picture(id, now());
                });
            }
            if (!due(e, now(), 0)) return;
            SourceConfig c = e.config;
            frame.set(image, Geometry.sensorTurn(info.sensorTurn, displayTurn, c.turn, front),
                    Geometry.mirrored(front, c.mirror));
            try {
                handOver(e, frame);
            } finally {
                frame.set(null, 0, false);
            }
        }, (state, asked) -> {
            if (entries.get(id) != e || e.use != use) return;
            if (state == SourceState.RUNNING) plan.running(id, now());
            else plan.failed(id, state, asked, now());
        });
        e.link.open();
    }

    private void closeCamera(Entry e) {
        e.use++;
        String id = e.config.id;
        Runnable done = () -> main.post(() -> {
            if (entries.get(id) == e) plan.closed(id, now());
        });
        CameraLink link = e.link;
        e.link = null;
        if (link == null) done.run();
        else link.closeThen(done);
    }

    private void askUnplugged(String id, String cameraId) {
        CameraManager m = context.getSystemService(CameraManager.class);
        if (m == null || !entries.containsKey(id)) return;
        Base.of(context).io(() -> {
            try {
                if (Arrays.asList(m.getCameraIdList()).contains(cameraId)) return;
            } catch (CameraAccessException | RuntimeException e) {
                Base.of(context).report("camera_list", e);
                return;
            }
            main.post(() -> {
                infos.remove(id); // Another camera can come back under this name.
                plan.unplugged(id);
            });
        });
    }

    /** Thread of the source. The question to the listener is only asked when it matters. */
    private boolean due(Entry e, long now, long takenMs) {
        return e.gate.due(now) || e.gate.due(now, true) && listener.wants(e.config.id, takenMs);
    }

    /** Thread of the source. */
    private void handOver(Entry e, RawFrame frame) {
        long start = now();
        try {
            listener.onFrame(e.config.id, frame);
        } finally {
            e.gate.finished(start, now(), strain);
        }
    }

    // --- Recorder

    private void applyRecorder() {
        Set<String> wanted = new HashSet<>();
        for (Entry e : views) wanted.add(e.config.series);
        for (Iterator<Map.Entry<String, Recorder>> i = recorders.entrySet().iterator(); i.hasNext(); ) {
            Map.Entry<String, Recorder> r = i.next();
            if (wanted.contains(r.getKey())) continue;
            r.getValue().link.close();
            i.remove();
        }
        for (String series : wanted) {
            if (recorders.containsKey(series)) continue;
            Recorder r = new Recorder();
            recorders.put(series, r);
            r.link = new RecorderLink(context, series, new RecorderLink.Listener() {
                @Override
                public void onBegin() {
                    for (Entry e : views) if (e.config.series.equals(series)) e.view = new ViewFrame(e.config);
                }

                @Override
                public void onRecorder(SourceState state) {
                    r.state = state;
                    for (Entry e : views) if (e.config.series.equals(series) && e.state != state) tell(e, state);
                }

                @Override
                public void onPicture(RecorderPicture picture) {
                    SourceHub.this.onRecorded(series, picture);
                }

                @Override
                public void onAgain(RecorderPicture picture) {
                    SourceHub.this.onAgain(series, picture);
                }

                @Override
                public void onEvent(String what) {
                    Stats.get().event(what);
                }
            });
            r.link.open();
        }
        for (Entry e : views) {
            SourceState state = recorders.get(e.config.series).state;
            if (e.state != state) tell(e, state);
        }
    }

    private void closeRecorder() {
        for (Recorder r : recorders.values()) r.link.close();
        recorders.clear();
    }

    /** For the numbers of the performance: the part of a picture's age that cannot be measured, at the most, or -1. */
    public long hiddenAgeMs() {
        long most = -1;
        for (Recorder r : recorders.values()) most = Math.max(most, r.link.hiddenMs());
        return most;
    }

    /** Thread of this recorder. All views of one video are from the same moment. */
    private void onRecorded(String series, RecorderPicture picture) {
        Stats.get().decoder(picture.waiting());
        for (Entry e : views) {
            if (!e.config.series.equals(series)) continue;
            if (picture.over()) return;
            Stats.get().picture(e.config.id);
            if (!due(e, now(), picture.takenMs())) continue;
            ViewFrame view = e.view;
            view.set(picture, e.config.mirror);
            long begin = now();
            try {
                handOver(e, view);
                if (view.read()) {
                    Stats.get().used(e.config.id, begin - picture.takenMs(), picture.takenMs(), view.detected());
                }
            } finally {
                view.set(null, false);
            }
        }
    }

    /** The pictures come in groups: detector and marks go on with a view that they have not looked at in the last one. */
    private void onAgain(String series, RecorderPicture picture) {
        for (Entry e : views) {
            if (!e.config.series.equals(series)) continue;
            if (picture.over()) return;
            if (!e.gate.due(now(), true) || !listener.wants(e.config.id, picture.takenMs())) continue;
            ViewFrame view = e.view;
            view.set(picture, e.config.mirror);
            long begin = now();
            try {
                listener.onWanted(e.config.id, view);
                if (view.detected()) Stats.get().used(e.config.id, begin - picture.takenMs(), picture.takenMs(), true);
            } finally {
                view.set(null, false);
                e.gate.finished(begin, now(), strain);
            }
        }
    }

    // --- Screen

    private void applyScreen() {
        if (parts.length == 0) {
            if (screen == null) return;
            screen.pause();
            main.post(() -> {
                if (parts.length == 0) closeScreen();
            });
            return;
        }
        if (screen != null) {
            try {
                DisplayMetrics d = displaySize();
                List<SourceConfig> all = new ArrayList<>();
                for (Entry e : parts) all.add(e.config);
                screen.show(ScreenArea.captureSize(all, d.widthPixels, d.heightPixels), d.densityDpi);
            } catch (RuntimeException e) {
                screenFailed = true;
                Base.of(context).report("screen", e);
                closeScreen();
            }
        }
        SourceState state = screen != null ? SourceState.RUNNING
                : screenFailed ? SourceState.FAILED
                : screenTaken ? SourceState.SCREEN_TAKEN : SourceState.NEEDS_CONSENT;
        for (Entry e : parts) {
            // These two belong to a running capture; the pictures themselves end them.
            boolean noView = state == SourceState.RUNNING
                    && (e.state == SourceState.BLOCKED || e.state == SourceState.NOT_SHOWN);
            if (e.state != state && !noView) tell(e, state);
        }
    }

    private void closeScreen() {
        if (screen == null) return;
        screen.close();
        screen = null;
    }

    private DisplayMetrics displaySize() {
        DisplayMetrics d = new DisplayMetrics();
        DisplayManager m = context.getSystemService(DisplayManager.class);
        Display display = m == null ? null : m.getDisplay(Display.DEFAULT_DISPLAY);
        if (display == null) throw new IllegalStateException("no display");
        display.getRealMetrics(d); // The capture shows the whole screen, with the system bars.
        return d;
    }

    /** Screen thread. */
    private void onScreen(Image image) {
        Image.Plane plane = image.getPlanes()[0];
        for (Entry e : parts) {
            long now = now();
            if (!due(e, now, 0)) continue;
            if (e.part == null) {
                e.part = new PartFrame();
                e.watch = new PartWatch();
                e.sample = new byte[PartWatch.W * PartWatch.H];
            }
            if (e.capture != capture) {
                e.capture = capture;
                e.watch.restart();
                e.seen = null;
            }
            SourceConfig c = e.config;
            boolean shown = e.anchor.look(plane.getBuffer(), plane.getRowStride(), plane.getPixelStride(),
                    image.getWidth(), image.getHeight(), c, now);
            e.part.set(plane.getBuffer(), plane.getRowStride(), plane.getPixelStride(), image.getWidth(),
                    image.getHeight(), c);
            try {
                e.part.grey(e.sample, PartWatch.W, PartWatch.H);
                PartWatch.State s = e.watch.look(e.sample, now);
                if (!shown && s != PartWatch.State.BLACK) s = PartWatch.State.AWAY;
                PartWatch.State told = s;
                if (s != e.seen) {
                    e.seen = s;
                    main.post(() -> onPart(e, told));
                }
                // Otherwise no pictures: a still part has stopped, and anything else is not the 360 picture.
                if (s == PartWatch.State.LIVE) handOver(e, e.part);
                else e.gate.finished(now, now(), strain);
            } finally {
                e.part.end();
            }
        }
    }

    private void onPart(Entry e, PartWatch.State s) {
        if (screen == null || entries.get(e.config.id) != e) return;
        SourceState state = s == PartWatch.State.BLACK ? SourceState.BLOCKED
                : s == PartWatch.State.AWAY ? SourceState.NOT_SHOWN : SourceState.RUNNING;
        if (e.state != state) tell(e, state);
    }

    // --- Display

    private void watchDisplay(boolean on) {
        DisplayManager m = context.getSystemService(DisplayManager.class);
        if (m == null || on == watchesDisplay) return;
        watchesDisplay = on;
        if (on) {
            m.registerDisplayListener(display, main);
            readTurn();
        } else {
            m.unregisterDisplayListener(display);
        }
    }

    private void readTurn() {
        DisplayManager m = context.getSystemService(DisplayManager.class);
        Display d = m == null ? null : m.getDisplay(Display.DEFAULT_DISPLAY);
        displayTurn = d == null ? 0 : d.getRotation() * 90;
    }

    private final DisplayManager.DisplayListener display = new DisplayManager.DisplayListener() {
        @Override
        public void onDisplayAdded(int id) {
        }

        @Override
        public void onDisplayRemoved(int id) {
        }

        @Override
        public void onDisplayChanged(int id) {
            if (id != Display.DEFAULT_DISPLAY) return;
            readTurn();
            if (screen != null) applyScreen();
        }
    };
}
