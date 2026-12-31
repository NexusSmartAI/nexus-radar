/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.client;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;
import android.os.SystemClock;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Shows Radar's live panel in a SurfaceView of a launcher: binds, connects again, opens and closes. Main thread only; the
 * listener is called on the main thread too. The panel changes the visibility of the SurfaceView, to hide old pictures; so
 * put it into a frame of your own, and hide the frame if you want to hide the panel. See docs/LAUNCHER_API.md.
 */
public final class RadarPanel {
    /** Not a value of the interface: no answer from Radar yet, or not any more. */
    public static final int STATE_CONNECTING = 100;
    /** Not a value of the interface: NexusRadar is not installed, or its panel is not available. It is tried again. */
    public static final int STATE_NOT_INSTALLED = 101;
    /** Not a value of the interface: Radar's process has ended. It is connected again after a pause, which grows. */
    public static final int STATE_ENDED = 102;

    public interface Listener {
        /** @param state RadarContract.STATE_... or one of the values above */
        void onState(int state);

        /** @param text empty with LEVEL_NONE, which never means that the way is clear */
        void onAlert(int level, String text);

        /**
         * Tells whether objects are recognised in the live pictures. Radar writes it on the picture too. Not called by a
         * Radar of version 1.
         *
         * @param detection RadarContract.DETECTION_...
         */
        default void onDetection(int detection) {
        }

        /**
         * Whether anything is chosen that Radar can watch. Comes before the state. Not called by a Radar before version 4.
         *
         * @param setUp RadarContract.SET_UP_...
         */
        default void onSetUp(int setUp) {
        }
    }

    /** The surface is made smaller than the view when the view has more pixels. */
    private static final int ENOUGH_PIXELS = 800 * 480;
    private static final long CLOSE_WAIT_MS = 500;

    private final Context context;
    private final SurfaceView view;
    private final Listener listener;
    /** Which app's panel to bind. The separate NexusRadar by default, or the launcher's own when it runs Radar itself. */
    private final String targetPackage;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable time = this::onTime;
    private final PanelLink link = new PanelLink(new Doing());
    private Connection connection;
    private IRadarPanel panel;
    /** What the launcher has said about its colours, or null. */
    private Boolean night;
    private String theme;
    private String ownCamera;

    /** Binds the separate NexusRadar app. Call it before the view is shown for the first time. */
    public RadarPanel(Context c, SurfaceView view, Listener listener) {
        this(c, view, listener, RadarContract.PACKAGE);
    }

    /**
     * @param targetPackage which app's panel to bind: {@link RadarContract#PACKAGE} for the separate app, or the
     *                      launcher's own package when it has the radar host built in. Call it before the view is shown.
     */
    public RadarPanel(Context c, SurfaceView view, Listener listener, String targetPackage) {
        context = c.getApplicationContext();
        this.view = view;
        this.listener = listener;
        this.targetPackage = targetPackage;
        // No camera pictures in screenshots and in the list of recent apps.
        view.setSecure(true);
        view.setVisibility(View.INVISIBLE);
        view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> fit(r - l, b - t));
        view.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder h) {
            }

            @Override
            public void surfaceChanged(SurfaceHolder h, int format, int width, int height) {
                link.onSurface(width, height, now());
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder h) {
                link.onSurfaceGone();
            }
        });
    }

    /** From onStart() of the activity. */
    public void start() {
        link.start(now());
    }

    /** From onStop() of the activity. */
    public void stop() {
        link.stop();
        main.removeCallbacks(time);
    }

    /** Open it with startActivityForResult after STATE_NOT_APPROVED, and only when the user has tapped something. */
    public static Intent approveIntent() {
        return new Intent(RadarContract.ACTION_APPROVE).setPackage(RadarContract.PACKAGE);
    }

    /** After RESULT_OK of {@link #approveIntent()}. */
    public void approved() {
        link.approved(now());
    }

    /** Stops Radar completely. Do not start it again without a tap by the user. */
    public void stopRadar() {
        IRadarPanel p = panel;
        if (p == null) return;
        try {
            p.stopRadar();
        } catch (RemoteException | RuntimeException e) {
            // Radar has ended, so it is stopped.
        }
    }

    /**
     * Starts Radar, if its owner has allowed that there with "Start with the car". Call it after a tap, or once
     * after each start of the player (save the boot count). The panel must be connected.
     *
     * @param answer called later on the main thread. False: not allowed, not connected, or a Radar older than version 3;
     *               after a tap open {@link #radarIntent} then
     */
    public void startRadar(Consumer<Boolean> answer) {
        start(answer, false);
    }

    /**
     * Only for a launcher that has Radar built in, after a tap: starts it also without "Start with the car".
     *
     * @param answer called later on the main thread. False: something is missing, so open the pages of Radar
     */
    public void startNow(Consumer<Boolean> answer) {
        start(answer, true);
    }

    /** Only for a launcher that has Radar built in: the colours for the pages of Radar. */
    public void night(boolean on) {
        night = on;
        tellNight();
    }

    /** Only for a launcher that has Radar built in: the name of its theme, for the drawing and the pages of Radar. */
    public void theme(String name) {
        theme = name;
        tellTheme();
    }

    private void tellTheme() {
        try {
            if (panel != null && theme != null) panel.theme(theme);
        } catch (RemoteException | RuntimeException e) {
            // Told again with the next connection.
        }
    }

    /**
     * Only for a launcher that has Radar built in: the camera that it is about to open itself, or null when it lets it go.
     * Without this word Radar would take the launcher for another app, and close its own cameras.
     */
    public void ownCamera(String cameraId) {
        ownCamera = cameraId;
        try {
            if (panel != null) panel.ownCamera(cameraId);
        } catch (RemoteException | RuntimeException e) {
            // Told again with the next connection.
        }
    }

    private void tellNight() {
        try {
            if (panel != null && night != null) panel.night(night);
        } catch (RemoteException | RuntimeException e) {
            // Told again with the next connection.
        }
    }

    private void start(Consumer<Boolean> answer, boolean tapped) {
        IRadarPanel p = panel;
        // An own thread, because the call waits for Radar.
        new Thread(() -> {
            boolean done = false;
            try {
                done = p != null && (tapped ? p.version() >= 4 && p.startNow() : p.version() >= 3 && p.startRadar());
            } catch (RemoteException | RuntimeException e) {
                // Radar has ended.
            }
            boolean started = done;
            main.post(() -> answer.accept(started));
        }, "radar-start").start();
    }

    /** Opens Radar itself, for example after STATE_STOPPED. Null when it is not installed. */
    public static Intent radarIntent(Context c) {
        return c.getPackageManager().getLaunchIntentForPackage(RadarContract.PACKAGE);
    }

    private static long now() {
        return SystemClock.elapsedRealtime();
    }

    private void onTime() {
        link.onTime(now());
    }

    private void fit(int width, int height) {
        if (width <= 0 || height <= 0) return;
        double scale = scale(width, height);
        if (scale >= 1) view.getHolder().setSizeFromLayout();
        else view.getHolder().setFixedSize((int) (width * scale), (int) (height * scale));
    }

    /**
     * A visible launcher must not make Radar more important than it is by its own service: Android may refuse a camera
     * to the app with the reversing view while a more important app holds it.
     */
    static int bindFlags(int sdk) {
        return Context.BIND_AUTO_CREATE | (sdk < 29 ? Context.BIND_WAIVE_PRIORITY
                : Context.BIND_NOT_FOREGROUND | Context.BIND_NOT_PERCEPTIBLE);
    }

    static double scale(int width, int height) {
        return Math.min(1, Math.sqrt((double) ENOUGH_PIXELS / ((double) width * height)));
    }

    private final class Connection implements ServiceConnection {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            if (connection != this) return;
            panel = IRadarPanel.Stub.asInterface(service);
            tellNight();
            tellTheme();
            if (ownCamera != null) ownCamera(ownCamera);
            link.onConnected(now());
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            if (connection == this) link.onEnded(now());
        }

        @Override
        public void onBindingDied(ComponentName name) {
            if (connection == this) link.onEnded(now());
        }

        @Override
        public void onNullBinding(ComponentName name) {
            if (connection == this) link.onEnded(now());
        }
    }

    /** One for each open(), so that late calls of an older one are not mixed in. Called on threads of the system. */
    private final class Events extends IRadarPanelEvents.Stub {
        @Override
        public void onState(int state) {
            main.post(() -> {
                if (events == this) link.onState(state, now());
            });
        }

        @Override
        public void onAlert(int level, String text) {
            main.post(() -> {
                if (events == this) link.onAlert(level, text);
            });
        }

        @Override
        public void onDetection(int detection) {
            main.post(() -> {
                if (events == this) link.onDetection(detection);
            });
        }

        @Override
        public void onSetUp(int setUp) {
            main.post(() -> {
                if (events == this) link.onSetUp(setUp);
            });
        }

        /** Comes only to PanelWatch. */
        @Override
        public void onWarning(int side, int level, String text) {
        }

        @Override
        public void onSound(boolean on) {
        }

        @Override
        public void onWatched(int front, int rear, int left, int right) {
        }
    }

    private Events events;

    private final class Doing implements PanelLink.Actions {
        @Override
        public boolean bind() {
            Connection c = new Connection();
            connection = c;
            boolean done = false;
            try {
                done = context.bindService(new Intent(RadarContract.ACTION_PANEL).setPackage(targetPackage), c,
                        bindFlags(Build.VERSION.SDK_INT));
            } catch (SecurityException e) {
                // Another app uses the name, or Radar does not offer the panel.
            }
            // Android wants this also after an answer of false.
            if (!done) unbind();
            return done;
        }

        @Override
        public void unbind() {
            Connection c = connection;
            connection = null;
            panel = null;
            events = null;
            try {
                if (c != null) context.unbindService(c);
            } catch (IllegalArgumentException e) {
                // It was never bound.
            }
        }

        @Override
        public void open(int width, int height) {
            Surface s = view.getHolder().getSurface();
            Events mine = new Events();
            events = mine;
            try {
                if (panel != null && s != null && s.isValid()) panel.open(s, width, height, mine);
            } catch (RemoteException | RuntimeException e) {
                // The connection will tell that Radar has ended.
            }
        }

        @Override
        public void resize(int width, int height) {
            try {
                if (panel != null) panel.resize(width, height);
            } catch (RemoteException | RuntimeException e) {
                // As above.
            }
        }

        /** The surface may be released when this returns, so it waits for Radar, but not for ever. */
        @Override
        public void close() {
            IRadarPanel p = panel;
            Events mine = events;
            events = null;
            CountDownLatch done = new CountDownLatch(1);
            // An own thread, because a Radar that hangs must not hold up the launcher.
            new Thread(() -> {
                try {
                    if (p != null && p.version() >= 4 && mine != null) p.closeMine(mine);
                    else if (p != null) p.close();
                } catch (RemoteException | RuntimeException e) {
                    // Then it draws no more.
                }
                done.countDown();
                main.post(() -> link.onClosed(now()));
            }, "radar-close").start();
            try {
                done.await(CLOSE_WAIT_MS, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        @Override
        public void cover(boolean on) {
            view.setVisibility(on ? View.INVISIBLE : View.VISIBLE);
        }

        @Override
        public void state(int state) {
            listener.onState(state);
        }

        @Override
        public void alert(int level, String text) {
            listener.onAlert(level, text);
        }

        @Override
        public void detection(int detection) {
            listener.onDetection(detection);
        }

        @Override
        public void setUp(int setUp) {
            listener.onSetUp(setUp);
        }

        @Override
        public void later(long ms) {
            main.removeCallbacks(time);
            main.postDelayed(time, ms);
        }
    }
}
