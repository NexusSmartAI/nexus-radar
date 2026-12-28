/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import android.Manifest;
import android.app.Activity;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.IBinder;

import com.hadesvault.radar.core.Base;
import com.hadesvault.radar.core.Radar;
import com.hadesvault.radar.core.RadarSettings;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.SettingsStore;
import com.hadesvault.radar.core.source.SourceConfig;

/**
 * Radar runs exactly as long as this visible service. It also feeds the widget and the floating window. From Android 10 on
 * the set-up of a screen part needs the service too; then Radar does not run, and the service ends with the set-up. Main
 * thread.
 */
public final class RadarService extends Service {
    private static final String SCREEN = "screen";
    private static final String WITH_CAR = "with_car";
    private static final String SET_UP = "set_up";

    private static RadarService current;
    /** startForegroundService was called, and Android has not started the service yet. */
    private static boolean waiting;
    private static boolean stopWhenStarted;

    private final Radar.Listener listener = this::show;
    /** Android's question about screen capture was answered with yes in this run. */
    private boolean screen;
    /** Only for the set-up. */
    private boolean setUp;
    private boolean setUpOver;
    private WidgetFeeder widget;
    private FloatingWindow window;

    /** After a tap by the user. @return false when Android does not allow it now or nothing can be watched */
    public static boolean start(Context c) {
        return start(c, null, null);
    }

    /**
     * Starts Radar, or goes on when it runs, with the answer to Android's question about screen capture. It hands the answer
     * to {@link Radar#screenAllowed}, because the service must first tell Android that it captures the screen.
     */
    public static boolean startWithScreen(Context c, int resultCode, Intent data) {
        return resultCode == Activity.RESULT_OK && data != null && start(c, data, null);
    }

    /** Lets the open set-up read the screen, without starting Radar and without saving the unfinished source. */
    public static boolean startSetUp(Context c, Intent data) {
        return start(c, data, SET_UP);
    }

    /** The way of "start with the car", also for a launcher. Any thread. @return false when the owner did not allow it */
    static boolean startAsAllowed(Context c) {
        RunPlan.CarStart how = withCar(c);
        if (how == RunPlan.CarStart.NOTHING) return false;
        Base.of(c).main(() -> {
            if (Radar.get(c).running()) return;
            if (how == RunPlan.CarStart.DIRECT) startWithCar(c);
            else Notices.askToStart(c);
        });
        return true;
    }

    /** Without a tap, so the cameras stay closed while another app uses one. */
    private static void startWithCar(Context c) {
        start(c, null, WITH_CAR);
    }

    /** @param mode SET_UP, WITH_CAR or null */
    private static boolean start(Context c, Intent answer, String mode) {
        OpenScreens.of(c);
        stopWhenStarted = false;
        if (!SET_UP.equals(mode) && !possible(c, answer != null || current != null && current.screen)) return false;
        Intent i = new Intent(c, RadarService.class);
        if (answer != null) i.putExtra(SCREEN, answer);
        if (mode != null) i.putExtra(mode, true);
        try {
            waiting = c.startForegroundService(i) != null;
        } catch (RuntimeException e) { // From Android 12 on also when the app is not allowed to start it now.
            waiting = false;
            Base.of(c).report("service_start", e);
        }
        return waiting;
    }

    public static void stop(Context c) {
        // Android ends the app when such a service is stopped before it has shown its notification.
        if (waiting) stopWhenStarted = true;
        else c.stopService(new Intent(c, RadarService.class));
    }

    /** After the user has allowed the location or the camera while Radar runs. */
    public static void permissionsChanged() {
        if (current == null) return;
        try {
            current.showNotification();
        } catch (RuntimeException e) {
            Base.of(current).report("service_types", e);
        }
    }

    static RunPlan.CarStart withCar(Context c) {
        RadarSettings s = SettingsStore.read(c);
        boolean notes = Build.VERSION.SDK_INT < 33 || granted(c, Manifest.permission.POST_NOTIFICATIONS);
        return RunPlan.withCar(Build.VERSION.SDK_INT, s.startWithCar, s.reverseChecked, s.noticeRead, has(s, true),
                granted(c, Manifest.permission.CAMERA), notes);
    }

    /** Whether a tap outside of the app can start Radar without any question. */
    static boolean ready(Context c) {
        RadarSettings s = SettingsStore.read(c);
        return s.noticeRead && has(s, true) && granted(c, Manifest.permission.CAMERA);
    }

    static boolean hasSource(Context c) {
        return !SettingsStore.read(c).confirmed().isEmpty();
    }

    static void widgetChanged() {
        if (current != null && current.widget != null) current.widget.changed();
    }

    static boolean active() {
        return current != null;
    }

    private static boolean possible(Context c, boolean screen) {
        RadarSettings s = SettingsStore.read(c);
        return RunPlan.canStart(Build.VERSION.SDK_INT, has(s, true), has(s, false),
                granted(c, Manifest.permission.CAMERA), types(c, screen));
    }

    private static boolean has(RadarSettings s, boolean camera) {
        for (SourceConfig x : s.confirmed()) {
            if (x.isCamera() == camera) return true;
        }
        return false;
    }

    private static int types(Context c, boolean screen) {
        boolean location = granted(c, Manifest.permission.ACCESS_FINE_LOCATION)
                || granted(c, Manifest.permission.ACCESS_COARSE_LOCATION);
        return RunPlan.types(Build.VERSION.SDK_INT, granted(c, Manifest.permission.CAMERA), location, screen);
    }

    private static boolean granted(Context c, String permission) {
        return c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        current = this;
        OpenScreens.of(this);
    }

    @Override
    @SuppressWarnings("deprecation")
    public int onStartCommand(Intent intent, int flags, int startId) {
        boolean stop = stopWhenStarted || intent == null;
        boolean forSetUp = intent != null && intent.getBooleanExtra(SET_UP, false);
        waiting = false;
        stopWhenStarted = false;
        Radar radar = Radar.get(this);
        Intent answer = intent == null ? null : intent.getParcelableExtra(SCREEN);
        try {
            boolean before = screen;
            screen |= answer != null;
            setUp = forSetUp && !radar.running();
            try {
                showNotification();
            } catch (RuntimeException e) {
                screen = before;
                throw e;
            }
            if (stop || !(setUp ? answer != null && radar.state().settingUp : possible(this, screen))) {
                stopSelf();
                return START_NOT_STICKY;
            }
            if (setUp) {
                radar.screenAllowed(Activity.RESULT_OK, answer);
                radar.listen(listener);
                return START_NOT_STICKY;
            }
            Notices.started(this);
            radar.start(!intent.getBooleanExtra(WITH_CAR, false));
            if (answer != null) radar.screenAllowed(Activity.RESULT_OK, answer);
            if (widget == null) widget = new WidgetFeeder(this);
            if (window == null) window = new FloatingWindow(this);
            radar.listen(listener);
        } catch (RuntimeException e) {
            Base.of(this).report("service", e);
            if (!radar.running()) stopSelf();
        }
        return START_NOT_STICKY;
    }

    private void showNotification() {
        if (Build.VERSION.SDK_INT < 29) startForeground(Notices.RUNNING, Notices.running(this, setUp));
        else startForeground(Notices.RUNNING, Notices.running(this, setUp), types(this, screen));
    }

    private void show(RadarState s) {
        if (setUp) {
            if (s.settingUp) return;
            setUpOver = true;
            stopSelf();
            return;
        }
        widget.show(s);
        window.show(s, Radar.get(this).settings(), OpenScreens.of(this).any());
    }

    @Override
    public void onDestroy() {
        Radar radar = Radar.get(this);
        radar.unlisten(listener);
        if (window != null) window.remove();
        // Stopped from outside, so reading the screen must end as well.
        if (setUp && !setUpOver) radar.endSetUp();
        radar.stop();
        if (current == this) current = null;
        if (widget != null) widget.end();
        else StatusWidget.showStopped(this);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
