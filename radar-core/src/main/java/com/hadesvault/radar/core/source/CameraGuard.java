/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import com.hadesvault.radar.core.Base;
import com.hadesvault.radar.core.Stats;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.File;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The only place in Radar where a camera is opened, so nothing can go around its rules: never on a player with a 360 app of
 * its maker, never on an unknown player before its owner has chosen it after a warning, never again on a player whose camera
 * service has crashed after our opening, and not while another app uses any camera, because nobody knows whether this player
 * can share them. Any thread.
 */
public final class CameraGuard {
    private static final String CRASHED = "crashed_on";
    /** The same as a file: a launcher asks the rule in another process, which would not see a new setting. */
    private static final String CRASH_FILE = "radar_camera_crash";
    /** Android tells the state of all cameras one after the other, just after it is asked. */
    static final long NEWS_MS = 200;

    private static CameraGuard one;

    private final Context context;
    private final CameraWatch watch = new CameraWatch();
    private final List<Runnable> open = new CopyOnWriteArrayList<>();
    private final SharedPreferences memory;
    private boolean watching;
    private long watchingMs;

    private CameraGuard(Context app) {
        context = app;
        memory = app.getSharedPreferences("radar_guard", Context.MODE_PRIVATE);
    }

    static synchronized CameraGuard of(Context c) {
        if (one == null) one = new CameraGuard(c.getApplicationContext());
        return one;
    }

    /** Cameras may not be used directly on this player now. Read by the pages too, so that they do not offer them. */
    public static boolean forbidden(Context c) {
        return !rule(c).open();
    }

    /** The same with the reason. Also for a launcher that Radar is built into, in its own process. */
    public static CameraRule rule(Context c) {
        return CameraRule.of(MakerApp.find(c) != null, of(c).hasCrashed(), CameraConsent.given(c), () -> LooksLike360.any(c));
    }

    private boolean hasCrashed() {
        // Another system on the same player may do it better.
        return watch.crashed() || Build.FINGERPRINT.equals(memory.getString(CRASHED, null))
                || CameraConsent.holds(crashFile(), Build.FINGERPRINT);
    }

    private File crashFile() {
        return new File(context.getFilesDir(), CRASH_FILE);
    }

    /** From now on hears what Android says about all cameras. Call it at least NEWS_MS before {@link #open}. */
    synchronized void listen(CameraManager m) {
        if (watching) return;
        m.registerAvailabilityCallback(news, new Handler(Looper.getMainLooper()));
        watching = true;
        watchingMs = SystemClock.elapsedRealtime();
    }

    void host(String cameraId) {
        watch.host(cameraId);
    }

    /**
     * Opens the camera, or says why not.
     *
     * @param end called when all cameras must be closed at once
     * @return null when it was asked for
     */
    SourceState open(CameraManager m, String id, CameraDevice.StateCallback events, Handler on, Runnable end)
            throws CameraAccessException {
        if (forbidden(context)) return SourceState.GUARDED;
        long now = SystemClock.elapsedRealtime();
        synchronized (this) {
            if (!watching || now - watchingMs < NEWS_MS || watch.others(now)) return SourceState.IN_USE;
        }
        open.add(end);
        watch.opening(id, now);
        boolean asked = false;
        try {
            m.openCamera(id, events, on);
            asked = true;
        } finally {
            if (!asked) closed(id, end);
        }
        return null;
    }

    void closed(String id, Runnable end) {
        if (open.remove(end)) watch.closed(id, SystemClock.elapsedRealtime());
    }

    private final CameraManager.AvailabilityCallback news = new CameraManager.AvailabilityCallback() {
        @Override
        public void onCameraUnavailable(String id) {
            watch.busy(id, SystemClock.elapsedRealtime());
        }

        @Override
        public void onCameraAvailable(String id) {
            if (!watch.free(id, SystemClock.elapsedRealtime())) return;
            memory.edit().putString(CRASHED, Build.FINGERPRINT).apply();
            CameraConsent.write(crashFile(), Build.FINGERPRINT);
            Base.of(context).report("camera_service_crashed", null);
            Stats.get().event("cameras_forbidden_after_crash");
            for (Runnable end : open) end.run();
        }
    };
}
