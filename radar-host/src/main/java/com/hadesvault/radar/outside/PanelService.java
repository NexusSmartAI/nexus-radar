/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.view.Surface;

import com.hadesvault.radar.KeptTheme;
import com.hadesvault.radar.Names;
import com.hadesvault.radar.car.Pace;
import com.hadesvault.radar.client.IRadarPanel;
import com.hadesvault.radar.client.IRadarPanelEvents;
import com.hadesvault.radar.client.RadarContract;
import com.hadesvault.radar.core.Radar;
import com.hadesvault.radar.core.RadarSettings;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.SourceView;
import com.hadesvault.radar.core.feature.AlertLevel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Live panel for launchers, see docs/LAUNCHER_API.md. Every app can bind it, so each call asks again who is calling.
 * It opens no camera, and starts Radar for other apps only if the owner has switched on "start with the car". Built into a
 * launcher it is not exported, and serves only the home screen of that launcher, which runs in another process.
 */
public final class PanelService extends Service {
    /** For pictures of the cameras; the car on its road is drawn faster while something moves, see {@link PanelTarget#pauseMs}. */
    private static final long CAMERAS_MS = 100;
    private static final long CLOSE_WAIT_MS = 400;

    /** The panel of one app. It stays in the map until its thread has ended, so a hanging one cannot be multiplied. */
    private final class Session {
        final String app;
        final DrawLoop loop = new DrawLoop(Pace.QUICK_MS, SystemClock::elapsedRealtime, () -> onEnded(this));
        final Pictures pictures = new Pictures(CAMERAS_MS, SystemClock::elapsedRealtime, loop::dirty);
        final AtomicBoolean closing = new AtomicBoolean();
        /** The newest one; the loop may still draw an older one. */
        volatile PanelTarget target;

        Session(String app) {
            this.app = app;
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    /** Guards itself and destroyed. */
    private final Map<String, Session> sessions = new HashMap<>();
    private boolean destroyed;
    /** Main thread. */
    private boolean ended;
    /** Main thread. */
    private static boolean showing;
    private final Set<Session> attached = new HashSet<>();
    private final Radar.Listener listener = this::show;
    // Fixed objects: however often an app calls, only one of each waits for the main thread.
    private final Runnable sync = this::sync;
    private final Runnable stopRadar = () -> RadarService.stop(this);
    private Approvals approvals;
    private final Watchers watchers = new Watchers(PanelService::isOwnApp, main::post, this::sound, sync);

    /** Whether a panel is open now. Main thread. */
    static boolean showing() {
        return showing;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        RadarService.tellHost(this);
        approvals = Approvals.of(this);
        approvals.onRemoved(this::onApprovalRemoved);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    /** Called when the last app has unbound; its binder may live on, so it must do nothing any more. */
    @Override
    public void onDestroy() {
        approvals.onRemoved(app -> { });
        synchronized (sessions) {
            destroyed = true;
            for (Session s : sessions.values()) s.loop.shut();
        }
        main.removeCallbacks(sync);
        Radar radar = Radar.get(this);
        ended = true;
        radar.ownCamera(null); // The launcher has gone, and says it again when it comes back.
        radar.unlisten(listener);
        watchers.end();
        for (Session s : attached) radar.removeSink(s.pictures);
        attached.clear();
        showing = false;
        super.onDestroy();
    }

    private final IRadarPanel.Stub binder = new IRadarPanel.Stub() {
        @Override
        public int version() {
            return RadarContract.VERSION;
        }

        @Override
        public void open(Surface surface, int width, int height, IRadarPanelEvents events) {
            String app = caller();
            if (app == null || surface == null || events == null || !PanelLimits.size(width, height)) {
                if (surface != null) surface.release();
                PanelTarget.tell(events, app == null ? RadarContract.STATE_NOT_APPROVED : RadarContract.STATE_CLOSED);
                return;
            }
            if (!PanelService.this.open(app, surface, width, height, events)) {
                PanelTarget.tell(events, RadarContract.STATE_CLOSED);
            }
        }

        @Override
        public void resize(int width, int height) {
            Session s = session(caller());
            PanelTarget t = s == null ? null : s.target;
            if (t == null || !PanelLimits.size(width, height)) return;
            t.resize(width, height);
            syncSoon();
        }

        @Override
        public void close() {
            close(session(caller()));
        }

        @Override
        public void closeMine(IRadarPanelEvents events) {
            Session s = session(caller());
            PanelTarget t = s == null ? null : s.target;
            if (t == null || events == null) return;
            if (t.belongsTo(events)) close(s);
            // The newer one stays; the older surface may still be in the middle of a picture.
            else s.loop.awaitGone(x -> x instanceof PanelTarget && ((PanelTarget) x).belongsTo(events), CLOSE_WAIT_MS);
        }

        private void close(Session s) {
            if (s == null) return;
            s.loop.shut();
            // One waiting call for each app is enough; more would use up the threads for calls.
            if (!s.closing.compareAndSet(false, true)) return;
            try {
                s.loop.awaitEnd(CLOSE_WAIT_MS);
            } finally {
                s.closing.set(false);
            }
        }

        @Override
        public void stopRadar() {
            if (caller() == null) return;
            main.removeCallbacks(stopRadar);
            main.post(stopRadar);
        }

        @Override
        public boolean startRadar() {
            String app = caller();
            if (app == null) return false;
            // The card of the launcher that Radar is built into asks at each start; for a tap it has startNow().
            if (app.equals(getPackageName())) return RadarService.startOnce(getApplicationContext(), false);
            return RadarService.startAsAllowed(getApplicationContext());
        }

        @Override
        public boolean startNow() {
            return isOwnApp() && RadarService.startNow(getApplicationContext());
        }

        @Override
        public void night(boolean on) {
            if (!isOwnApp()) return;
            main.post(() -> remember(on));
        }

        @Override
        public void theme(String name) {
            if (!isOwnApp() || name == null || name.length() > PanelLimits.THEME) return;
            main.post(() -> {
                if (!KeptTheme.keep(PanelService.this, name)) return;
                for (Session s : PanelService.this.open()) s.loop.dirty();
            });
        }

        @Override
        public void ownCamera(String cameraId) {
            if (!isOwnApp()) return;
            main.post(() -> {
                if (!ended) Radar.get(PanelService.this).ownCamera(cameraId);
            });
        }

        @Override
        public void watch(IRadarPanelEvents events) {
            watchers.watch(events);
        }

        @Override
        public void unwatch(IRadarPanelEvents events) {
            watchers.unwatch(events);
        }

        @Override
        public void sound(boolean on) {
            watchers.sound(on);
        }
    };

    /** The launcher that Radar is built into; its home screen runs in another process of the same app. */
    private static boolean isOwnApp() {
        return Binder.getCallingUid() == Process.myUid();
    }

    /** For pages that are opened without the launcher, for example from the notification. */
    private void remember(boolean night) {
        Radar radar = Radar.get(this);
        int theme = night ? RadarSettings.THEME_NIGHT : RadarSettings.THEME_DAY;
        if (radar.settings().theme == theme) return;
        radar.settings().theme = theme;
        radar.save();
    }

    /** The switch in the settings of the launcher; the same one stands on the pages of Radar. */
    private void sound(boolean on) {
        Radar radar = Radar.get(this);
        if (radar.settings().muted != on) return;
        radar.settings().muted = !on;
        radar.save();
    }

    /** The approved app that makes the present call, or null. */
    private String caller() {
        if (isOwnApp()) return getPackageName(); // No approval needed.
        int uid = Binder.getCallingUid();
        try {
            PackageManager m = getPackageManager();
            return approvals.caller(m.getPackagesForUid(uid), app -> Signers.print(m, app));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private Session session(String app) {
        if (app == null) return null;
        synchronized (sessions) {
            return sessions.get(app);
        }
    }

    private boolean open(String app, Surface surface, int width, int height, IRadarPanelEvents events) {
        synchronized (sessions) {
            Session s = sessions.get(app);
            boolean fresh = s == null;
            if (destroyed || fresh && sessions.size() >= PanelLimits.PANELS) {
                surface.release();
                return false;
            }
            if (fresh) s = new Session(app);
            Session mine = s;
            PanelTarget[] self = new PanelTarget[1];
            PanelTarget t = new PanelTarget(this, surface, width, height, app.equals(getPackageName()), events, s.pictures, () -> {
                // An older surface of the same app does not matter any more.
                if (mine.target == self[0]) mine.loop.shut();
            }, s.loop::dirty);
            self[0] = t;
            PanelTarget before = s.target;
            s.target = t; // First, because the other app can die at any moment.
            if (!t.watch() || !s.loop.put(t)) {
                s.target = before;
                t.release();
                return false;
            }
            if (fresh) {
                sessions.put(app, s);
                new Thread(s.loop, "panel").start(); // Own thread: see DrawLoop.
            }
        }
        // The user can have taken the approval back since this call began.
        if (caller() == null) onApprovalRemoved(app);
        syncSoon();
        return true;
    }

    /** Thread of the loop. */
    private void onEnded(Session s) {
        synchronized (sessions) {
            sessions.remove(s.app, s);
            if (destroyed) return;
        }
        syncSoon();
    }

    private void onApprovalRemoved(String app) {
        Session s = session(app);
        if (s == null) return;
        s.loop.shut();
        PanelTarget t = s.target;
        if (t != null) t.tellNotApproved();
    }

    private void syncSoon() {
        main.removeCallbacks(sync);
        main.post(sync);
    }

    private List<Session> open() {
        synchronized (sessions) {
            return new ArrayList<>(sessions.values());
        }
    }

    private void sync() {
        synchronized (sessions) {
            if (destroyed) return;
        }
        Radar radar = Radar.get(this);
        List<Session> now = open();
        attached.removeIf(s -> {
            if (now.contains(s)) return false;
            radar.removeSink(s.pictures);
            return true;
        });
        for (Session s : now) {
            if (attached.add(s)) radar.addSink(s.pictures);
        }
        showing = !now.isEmpty();
        if (!showing && watchers.none()) {
            radar.unlisten(listener);
            return;
        }
        radar.listen(listener);
        show(radar.state());
    }

    private void show(RadarState state) {
        long ms = SystemClock.elapsedRealtime();
        RadarSettings settings = Radar.get(this).settings();
        boolean car = settings.display == RadarSettings.DISPLAY_CAR;
        for (Session s : open()) {
            PanelTarget t = s.target;
            if (t == null) continue;
            t.show(Shown.of(this, state, t.views(), car), settings.noticeRead, ms);
            boolean alert = t.alertDiffers();
            if (t.differs(ms)) s.loop.dirty(alert);
        }
        if (watchers.none()) return;
        AlertLevel level = state.running ? state.alert.level : AlertLevel.NONE;
        SourceView from = level == AlertLevel.NONE ? null : state.source(state.alert.sourceId);
        watchers.tell(Sides.of(state), Watchers.side(from == null ? null : from.config.place), Shown.panelLevel(level),
                level == AlertLevel.NONE ? "" : Names.of(this, state.alert, state), !settings.muted, ms);
    }
}
