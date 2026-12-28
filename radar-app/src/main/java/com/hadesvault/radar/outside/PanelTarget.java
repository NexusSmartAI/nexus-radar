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

import com.hadesvault.radar.client.IRadarPanelEvents;
import com.hadesvault.radar.client.RadarContract;

import java.util.concurrent.atomic.AtomicBoolean;

/** One surface of another app, with the callback that belongs to it. Nothing here trusts the other app. */
final class PanelTarget implements DrawLoop.Target, IBinder.DeathRecipient {
    private final Surface surface;
    private final IRadarPanelEvents events;
    private final Pictures pictures;
    private final Painter painter;
    private final Runnable gone;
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

    /** @param gone called on any thread when the other app has died */
    PanelTarget(Context c, Surface surface, int width, int height, IRadarPanelEvents events, Pictures pictures,
            Runnable gone) {
        this.surface = surface;
        this.events = events;
        this.pictures = pictures;
        this.gone = gone;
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

    void resize(int w, int h) {
        width = w;
        height = h;
    }

    int views() {
        return ViewChoice.room(width, height);
    }

    /** Main thread. */
    void show(Shown s, long now) {
        int n = Math.max(1, s.tiles.size());
        int columns = ViewChoice.columns(n, width, height);
        pictures.want(s.ids(), width / columns, height / ViewChoice.rows(n, columns));
        shown = s;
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
        try {
            if (!surface.isValid()) return false;
            c = surface.lockCanvas(null);
            // The real size comes from the other app and can differ from what it told us.
            good = c != null && PanelLimits.size(c.getWidth(), c.getHeight());
            if (good) painter.draw(c, c.getWidth(), c.getHeight(), s, pictures);
        } catch (RuntimeException e) {
            good = false; // The surface is gone or has a format that cannot be drawn.
        }
        try {
            if (c != null) surface.unlockCanvasAndPost(c);
        } catch (RuntimeException e) {
            good = false;
        }
        return good;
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
