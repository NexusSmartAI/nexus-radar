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
import android.os.Binder;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;
import android.widget.Toast;

import com.hadesvault.radar.RadarHost;
import com.hadesvault.radar.RadarNeeds;
import com.hadesvault.radar.core.Base;
import com.hadesvault.radar.core.Radar;
import com.hadesvault.radar.core.RadarSettings;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.SettingsStore;
import com.hadesvault.radar.core.Stats;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.host.R;

import java.util.function.Supplier;

/**
 * Radar runs exactly as long as this visible service. When its process is ended from outside, Android starts the service
 * again without an intent, and Radar goes on, see {@link StartOnce}. It also feeds the widget and the floating window. From Android 10 on
 * the set-up of a screen part needs the service too; then Radar does not run, and the service ends with the set-up. Main
 * thread.
 */
public final class RadarService extends Service {
    private static final String SCREEN = "screen";
    private static final String WITH_CAR = "with_car";
    private static final String SET_UP = "set_up";
    private static final String AGAIN = "again";
    /** The words of the notification do not change more often. */
    private static final long FACE_MS = 2000;
    /** So often it is looked whether the other app with a Radar was installed meanwhile. */
    private static final long OTHER_MS = 60_000;

    private static volatile RadarService current;
    /** startForegroundService was called, and Android has not started the service yet. */
    private static boolean waiting;
    private static boolean stopWhenStarted;
    private static boolean hostTold;

    private final Radar.Listener listener = this::show;
    /** Android's question about screen capture was answered with yes in this run. */
    private boolean screen;
    /** Only for the set-up. */
    private boolean setUp;
    private boolean setUpOver;
    private WidgetFeeder widget;
    private FloatingWindow window;
    private Notices.Face face;
    private long faceMs;
    private long otherMs;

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

    /**
     * The same for the app that Radar is built into, but only once in each start of the player. Any thread.
     *
     * @param told Android itself has just told that the player has started
     */
    static boolean startOnce(Context c, boolean told) {
        // Used up also when it is not allowed: switched on later, it counts from the next start of the player.
        if (!StartOnce.take(c, told)) return StartOnce.mayComeBack(c) && comeBack(c);
        if (startAsAllowed(c)) return true;
        // What ran before this start of the car is over then, and must not come back by itself.
        if (!active()) StartOnce.ended(c);
        return false;
    }

    /** The process was ended while Radar ran, which the owner had started in one way or the other. Any thread. */
    private static boolean comeBack(Context c) {
        RunPlan.CarStart how = howBack(c);
        if (how == RunPlan.CarStart.NOTHING || !possible(c, false)) return false;
        Base.of(c).main(() -> {
            if (Radar.get(c).running()) return;
            if (how == RunPlan.CarStart.DIRECT) {
                start(c, null, AGAIN);
            } else {
                StartOnce.ended(c); // One question is enough.
                Notices.askToStart(c);
            }
        });
        return true;
    }

    private static RunPlan.CarStart howBack(Context c) {
        boolean notes = Build.VERSION.SDK_INT < 33 || granted(c, Manifest.permission.POST_NOTIFICATIONS);
        return RunPlan.comeBack(Build.VERSION.SDK_INT, notes, OpenScreens.inFront(c));
    }

    /**
     * From the process of a launcher that Radar is built into, when that has seen Radar's process end. Android starts such a
     * service again by itself, but after the second fault within a minute only after half an hour. The service itself knows
     * whether it may go on, see {@link StartOnce}. Reads nothing here: the settings belong to the other process.
     *
     * @return false when Android does not allow it now
     */
    public static boolean again(Context c) {
        try {
            return c.startForegroundService(new Intent(c, RadarService.class).putExtra(AGAIN, true)) != null;
        } catch (RuntimeException e) { // From Android 12 on, unless the launcher is in front.
            return false;
        }
    }

    /**
     * After a tap in the launcher that Radar is built into. Any thread.
     *
     * @return false when only the pages of Radar can go on, for example because the camera is not allowed yet
     */
    static boolean startNow(Context c) {
        if (!ready(c)) return false;
        Base.of(c).main(() -> {
            if (!Radar.get(c).running()) start(c);
        });
        return true;
    }

    /**
     * After the one tap on the welcome page of a launcher and Android's questions. Only what needs nothing more: the video of the
     * recorder, when its files may be read and the owner has not switched "start with the car" off. Main thread.
     */
    static void startAfterSetUp(Context c) {
        RadarSettings s = Radar.get(c).settings();
        if (Radar.get(c).running() || otherRadar(c)) return;
        if (RunPlan.afterSetUp(s.startWithCar, s.noticeRead, RadarNeeds.recorder(s), !RadarNeeds.files(c))) startWithCar(c);
    }

    /** Without a tap, so the cameras stay closed while the car drives backwards or another app may show it. */
    private static void startWithCar(Context c) {
        start(c, null, WITH_CAR);
    }

    /** @param mode SET_UP, WITH_CAR, AGAIN or null */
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
        if (!waiting && current == null) Notices.stopped(c); // One that an ended process has left.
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
        if (otherRadar(c)) return RunPlan.CarStart.NOTHING;
        RadarSettings s = SettingsStore.read(c);
        boolean notes = Build.VERSION.SDK_INT < 33 || granted(c, Manifest.permission.POST_NOTIFICATIONS);
        return RunPlan.withCar(Build.VERSION.SDK_INT, s.startWithCar, s.reverseChecked, s.noticeRead,
                RadarNeeds.cameras(c, s), RadarNeeds.recorder(s), granted(c, Manifest.permission.CAMERA), notes);
    }

    /** Whether a tap outside of the app can start Radar without any question. */
    static boolean ready(Context c) {
        RadarSettings s = SettingsStore.read(c);
        if (!s.noticeRead || otherRadar(c)) return false;
        return RadarNeeds.recorder(s) ? !RadarNeeds.files(c)
                : RadarNeeds.cameras(c, s) && granted(c, Manifest.permission.CAMERA);
    }

    /** Two apps with a Radar would take the cameras from each other. */
    private static boolean otherRadar(Context c) {
        return RadarHost.get().otherRadar(c) != null;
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
        if (otherRadar(c)) return false;
        RadarSettings s = SettingsStore.read(c);
        boolean parts = false;
        for (SourceConfig x : s.confirmed()) parts |= x.isScreen();
        return RunPlan.canStart(Build.VERSION.SDK_INT, RadarNeeds.cameras(c, s), parts, RadarNeeds.recorder(s),
                granted(c, Manifest.permission.CAMERA), types(c, screen));
    }

    /**
     * Radar can have switched "start with the car" on by itself, which its host must know once. Main thread; called by
     * everything of Radar that Android can open first.
     */
    public static void tellHost(Context c) {
        if (hostTold) return;
        hostTold = true;
        if (SettingsStore.read(c).startWithCar) RadarHost.get().startsWithCar(c.getApplicationContext(), true);
    }

    private static int types(Context c, boolean screen) {
        boolean location = granted(c, Manifest.permission.ACCESS_FINE_LOCATION)
                || granted(c, Manifest.permission.ACCESS_COARSE_LOCATION);
        // Android then shows that Radar uses the camera, so only when it does.
        RadarSettings s = SettingsStore.read(c);
        boolean camera = granted(c, Manifest.permission.CAMERA) && RadarNeeds.cameras(c, s);
        return RunPlan.orFiles(Build.VERSION.SDK_INT, RunPlan.types(Build.VERSION.SDK_INT, camera, location, screen),
                RadarNeeds.recorder(s));
    }

    private static boolean granted(Context c, String permission) {
        return c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        current = this;
        tellHost(this);
        OpenScreens.of(this);
    }

    @Override
    @SuppressWarnings("deprecation")
    public int onStartCommand(Intent intent, int flags, int startId) {
        Radar radar = Radar.get(this);
        // Android starts it again after the end of the process. Then nobody has tapped, and Android's question about the
        // screen is not answered any more.
        boolean again = intent == null || intent.getBooleanExtra(AGAIN, false);
        boolean back = again && (radar.running() || StartOnce.mayComeBack(this));
        if (again && !back && StartOnce.wasEnded(this)) Base.of(this).report("came_back_too_often", null);
        boolean stop = stopWhenStarted || again && !back;
        boolean forSetUp = intent != null && intent.getBooleanExtra(SET_UP, false);
        waiting = false;
        stopWhenStarted = false;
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
            boolean fresh = !radar.running();
            // Android has let the service come back, but from Android 11 on without a camera and without the speed. Such a Radar
            // would only look as if it watched, so it asks for the tap that gives both.
            if (back && fresh && howBack(this) != RunPlan.CarStart.DIRECT) {
                if (howBack(this) == RunPlan.CarStart.ASK) Notices.askToStart(this);
                StartOnce.ended(this); // One question is enough.
                stopSelf();
                return START_NOT_STICKY;
            }
            Notices.started(this);
            boolean tapped = !back && !intent.getBooleanExtra(WITH_CAR, false);
            // Stopped by the user, it stays stopped until the next start of the player.
            boolean first = StartOnce.take(this, false);
            radar.start(tapped, !tapped && (!back || first), RadarHost.get()::reversing);
            if (fresh) {
                StartOnce.began(this, back);
                if (back) Base.of(this).report("came_back", null);
                Stats.get().event(back ? "start_again" : tapped ? "start_tap" : "start_car");
                RadarHost.get().started(this);
            }
            if (answer != null) radar.screenAllowed(Activity.RESULT_OK, answer);
            if (widget == null) widget = new WidgetFeeder(this);
            if (window == null) window = new FloatingWindow(this);
            radar.listen(listener);
            return START_STICKY;
        } catch (RuntimeException e) {
            Base.of(this).report("service", e);
            if (radar.running()) return START_STICKY;
            // From Android 12 on it may not come back without a tap.
            if (back && howBack(this) == RunPlan.CarStart.ASK) Notices.askToStart(this);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private void showNotification() {
        if (setUp) face = Notices.Face.SETTING_UP;
        else if (face == null || face == Notices.Face.SETTING_UP) face = Notices.Face.STARTING;
        if (Build.VERSION.SDK_INT < 29) startForeground(Notices.RUNNING, Notices.running(this, face));
        else startForeground(Notices.RUNNING, Notices.running(this, face), types(this, screen));
    }

    private void showFace(Notices.Face now) {
        long ms = SystemClock.elapsedRealtime();
        if (now == face || ms - faceMs < FACE_MS) return;
        face = now;
        faceMs = ms;
        Notices.change(this, now);
    }

    /** The owner can install the separate app while this Radar runs, and from then on only that one may. */
    private boolean otherCame() {
        long now = SystemClock.elapsedRealtime();
        if (now - otherMs < OTHER_MS) return false;
        otherMs = now;
        if (!otherRadar(this)) return false;
        Stats.get().event("stopped_for_the_other_app");
        Toast.makeText(getApplicationContext(), R.string.other_radar, Toast.LENGTH_LONG).show();
        stopSelf();
        return true;
    }

    private void show(RadarState s) {
        if (setUp) {
            if (s.settingUp) return;
            setUpOver = true;
            stopSelf();
            return;
        }
        if (s.running && otherCame()) return;
        showFace(Notices.Face.of(s));
        // Made once for both, and only when one of them is there.
        Shown[] made = new Shown[1];
        RadarSettings settings = Radar.get(this).settings();
        Supplier<Shown> seen = () -> {
            if (made[0] == null) made[0] = Shown.of(this, s, 1, settings.display == RadarSettings.DISPLAY_CAR);
            return made[0];
        };
        widget.show(seen);
        // The launcher's own card shows the same picture already.
        boolean card = !RadarHost.get().ownApp() && PanelService.showing();
        window.show(s, settings, card || OpenScreens.of(this).any(), seen);
    }

    @Override
    public void onDestroy() {
        Radar radar = Radar.get(this);
        radar.unlisten(listener);
        if (window != null) window.remove();
        // Stopped from outside, so reading the screen must end as well.
        if (setUp && !setUpOver) radar.endSetUp();
        radar.stop();
        StartOnce.ended(this);
        if (current == this) current = null;
        Notices.stopped(this); // After the last change of its words.
        if (widget != null) widget.end();
        else StatusWidget.showStopped(this);
        super.onDestroy();
    }

    /**
     * The binder can do nothing. A launcher that has Radar built in holds it, without BIND_AUTO_CREATE, only to be told when
     * the process of Radar ends. Such a connection neither starts the service nor keeps it alive.
     */
    @Override
    public IBinder onBind(Intent intent) {
        return new Binder();
    }
}
