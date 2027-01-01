/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import android.content.Context;
import android.graphics.Canvas;
import android.os.IBinder;
import android.os.RemoteException;
import android.view.Surface;

import com.hadesvault.radar.car.Pace;
import com.hadesvault.radar.client.IRadarPanelEvents;
import com.hadesvault.radar.client.RadarContract;

import java.util.concurrent.atomic.AtomicBoolean;

/** One surface of another app, with the callback that belongs to it. Nothing here trusts the other app. */
final class PanelTarget implements DrawLoop.Target, IBinder.DeathRecipient {
    /** Nobody knows what the other app does with its surface, so it gets the same drawing again now and then. */
    private static final long AGAIN_MS = 2000;

    /** Between two pictures of the cameras, which come no faster. */
    private static final long CAMERAS_MS = 100;

    private final PanelCanvas surface;
    private final Pace pace = new Pace();
    private final IRadarPanelEvents events;
    private final Pictures pictures;
    private final Painter painter;
    private final Runnable gone;
    private final Runnable again;
    private final AtomicBoolean released = new AtomicBoolean();
    private volatile int width;
    private volatile int height;
    private volatile Shown shown;
    // Main thread.
    private int toldState = -1;
    private long toldMs;
    private int toldLevel = RadarContract.LEVEL_NONE;
    private String toldAlert = "";
    private int toldDetection = Shown.DETECTION_UNKNOWN;
    private int toldSetUp = -1;
    private Shown drawn;
    private long drawnMs;
    private volatile boolean resized;

    /**
     * @param own   it is the launcher that Radar is built into
     * @param gone  called on any thread when the other app has died
     * @param again called on the drawing thread when the next picture should come soon, although nothing is new
     */
    PanelTarget(Context c, Surface surface, int width, int height, boolean own, IRadarPanelEvents events, Pictures pictures,
            Runnable gone, Runnable again) {
        this.surface = new PanelCanvas(c, surface, own);
        this.events = events;
        this.pictures = pictures;
        this.gone = gone;
        this.again = again;
        painter = new Painter(c);
        resize(width, height);
    }

    /** @return false when the other app is dead already */
    boolean watch() {
        try {
            events.asBinder().linkToDeath(this, 0);
            return true;
        } catch (RemoteException | RuntimeException e) {
            return false;
        }
    }

    /** @param other as the calling app has handed it over just now */
    boolean belongsTo(IRadarPanelEvents other) {
        return other != null && other.asBinder().equals(events.asBinder());
    }

    void resize(int w, int h) {
        width = w;
        height = h;
        resized = true;
    }

    /**
     * Main thread, after {@link #show}. Pictures of the cameras can get too old at any moment, so with them it is always so.
     *
     * @return whether the drawing would look different now, or is old enough to be made again in any case
     */
    boolean differs(long now) {
        Shown s = shown;
        boolean same = !resized && drawn != null && s.car != null && drawn.car != null && s.car.same(drawn.car);
        if (same && now - drawnMs < AGAIN_MS && !painter.differs(s, now)) return false;
        resized = false;
        drawn = s;
        drawnMs = now;
        return true;
    }

    /** Main thread, before {@link #differs}: an alert has come, changed or gone since the last drawing. */
    boolean alertDiffers() {
        return shown.alertDiffers(drawn);
    }

    int views() {
        return ViewChoice.room(width, height);
    }

    /** Main thread. @param noticeRead see RadarContract.SET_UP_NOTICE */
    void show(Shown s, boolean noticeRead, long now) {
        int n = Math.max(1, s.tiles.size());
        int columns = ViewChoice.columns(n, width, height);
        pictures.want(s.ids(), width / columns, height / ViewChoice.rows(n, columns));
        shown = s;
        // First, because it says what "stopped" means.
        int setUp = s.nothingSetUp ? RadarContract.SET_UP_NEEDED
                : noticeRead ? RadarContract.SET_UP_DONE : RadarContract.SET_UP_NOTICE;
        if (setUp != toldSetUp) {
            toldSetUp = setUp;
            try {
                events.onSetUp(setUp);
            } catch (RemoteException | RuntimeException e) {
                gone.run();
                return;
            }
        }
        int state = s.panelState();
        // Repeated, so that the other side notices when Radar hangs.
        if (state != toldState || s.running && now - toldMs >= RadarContract.REPEAT_MS) {
            toldState = state;
            toldMs = now;
            tell(events, state);
        }
        if (s.detection != toldDetection && s.detection != Shown.DETECTION_UNKNOWN) {
            toldDetection = s.detection;
            try {
                events.onDetection(toldDetection);
            } catch (RemoteException | RuntimeException e) {
                gone.run();
                return;
            }
        }
        if (s.panelLevel() == toldLevel && s.alert.equals(toldAlert)) return;
        toldLevel = s.panelLevel();
        toldAlert = s.alert;
        try {
            events.onAlert(toldLevel, toldAlert);
        } catch (RemoteException | RuntimeException e) {
            gone.run();
        }
    }

    /** The calls are one-way, so the other app cannot hold them up. */
    static void tell(IRadarPanelEvents events, int state) {
        try {
            if (events != null) events.onState(state);
        } catch (RemoteException | RuntimeException e) {
            // Dead, or not the callback it says it is. The death notice or the next open() cleans up.
        }
    }

    @Override
    public boolean draw() {
        Shown s = shown;
        if (s == null) return true;
        Canvas c = null;
        boolean good = false;
        boolean moving = false;
        try {
            if (!surface.valid()) return false;
            c = surface.lock();
            // The real size comes from the other app and can differ from what it told us.
            good = c != null && PanelLimits.size(c.getWidth(), c.getHeight());
            if (good) moving = painter.draw(c, c.getWidth(), c.getHeight(), s, pictures);
        } catch (RuntimeException e) {
            good = false; // The surface is gone or has a format that cannot be drawn.
        }
        try {
            if (c != null) pace.took(surface.post(c));
        } catch (RuntimeException e) {
            good = false;
        }
        if (good && moving) again.run();
        return good;
    }

    @Override
    public long pauseMs() {
        Shown s = shown;
        return s == null || s.car == null ? CAMERAS_MS : pace.next(surface.share());
    }

    @Override
    public void failed() {
        tell(events, RadarContract.STATE_CLOSED);
    }

    void tellNotApproved() {
        tell(events, RadarContract.STATE_NOT_APPROVED);
    }

    @Override
    public void release() {
        if (!released.compareAndSet(false, true)) return;
        try {
            events.asBinder().unlinkToDeath(this, 0);
        } catch (RuntimeException e) {
            // It was not linked, or is dead.
        }
        surface.release();
    }

    @Override
    public void binderDied() {
        gone.run();
    }
}
