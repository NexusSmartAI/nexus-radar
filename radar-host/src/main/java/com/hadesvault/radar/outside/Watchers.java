/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import android.os.IBinder;
import android.os.RemoteException;

import com.hadesvault.radar.client.IRadarPanelEvents;
import com.hadesvault.radar.client.RadarContract;
import com.hadesvault.radar.core.source.Place;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Who hears the warnings without a picture: the home screen of the launcher that Radar is built into, also while its map is
 * seen. Another app gets nothing here, because nobody has asked the owner about it. The calls come on threads of the system;
 * all else happens on the main thread.
 */
final class Watchers {
    /** More than home and settings together need. The oldest one goes. */
    static final int MOST = 4;

    private final class Watcher implements IBinder.DeathRecipient {
        final IRadarPanelEvents events;
        private int side;
        private int level = -1;
        private String text = "";
        private long toldMs;
        /** Null: not told yet. */
        private Boolean sound;
        /** Null: not told yet. */
        private Sides sides;
        private long sidesMs;

        Watcher(IRadarPanelEvents events) {
            this.events = events;
        }

        void tell(Sides sides, int side, int level, String text, boolean sound, long now) throws RemoteException {
            if (this.sound == null || this.sound != sound) {
                this.sound = sound;
                events.onSound(sound);
            }
            // Before the warning, so that nobody gets one for a side that is said to be unwatched.
            if (!sides.equals(this.sides) || sides.known() && now - sidesMs >= RadarContract.REPEAT_MS) {
                this.sides = sides;
                sidesMs = now;
                events.onWatched(sides.front, sides.rear, sides.left, sides.right);
            }
            boolean same = side == this.side && level == this.level && text.equals(this.text);
            // Repeated while it stands, so that the other side notices when Radar hangs.
            if (same && (level == RadarContract.LEVEL_NONE || now - toldMs < RadarContract.REPEAT_MS)) return;
            this.side = side;
            this.level = level;
            this.text = text;
            toldMs = now;
            events.onWarning(side, level, text);
        }

        @Override
        public void binderDied() {
            main.execute(() -> drop(this));
        }
    }

    private final BooleanSupplier ownApp;
    private final Executor main;
    private final Consumer<Boolean> saveSound;
    private final Runnable changed;
    private final List<Watcher> all = new ArrayList<>();
    private boolean ended;

    /**
     * @param ownApp    whether the present call comes from our own app; asked on the thread of the call
     * @param saveSound gets the wish of the launcher, on the main thread
     * @param changed   called on the main thread when somebody has come or gone
     */
    Watchers(BooleanSupplier ownApp, Executor main, Consumer<Boolean> saveSound, Runnable changed) {
        this.ownApp = ownApp;
        this.main = main;
        this.saveSound = saveSound;
        this.changed = changed;
    }

    // --- Calls of the launcher, on any thread

    void watch(IRadarPanelEvents events) {
        if (!ownApp.getAsBoolean() || events == null) return;
        main.execute(() -> add(events));
    }

    void unwatch(IRadarPanelEvents events) {
        if (!ownApp.getAsBoolean() || events == null) return;
        main.execute(() -> drop(find(events)));
    }

    void sound(boolean on) {
        if (!ownApp.getAsBoolean()) return;
        main.execute(() -> {
            if (!ended) saveSound.accept(on);
        });
    }

    // --- Main thread

    boolean none() {
        return all.isEmpty();
    }

    private Watcher find(IRadarPanelEvents events) {
        for (Watcher w : all) {
            if (w.events.asBinder().equals(events.asBinder())) return w;
        }
        return null;
    }

    private void add(IRadarPanelEvents events) {
        if (ended || find(events) != null) return;
        Watcher w = new Watcher(events);
        try {
            events.asBinder().linkToDeath(w, 0);
        } catch (RemoteException | RuntimeException e) {
            return; // Dead already.
        }
        if (all.size() >= MOST) remove(all.get(0));
        all.add(w);
        changed.run();
    }

    private void remove(Watcher w) {
        all.remove(w);
        try {
            w.events.asBinder().unlinkToDeath(w, 0);
        } catch (RuntimeException e) {
            // It is dead.
        }
    }

    private void drop(Watcher w) {
        if (w == null || !all.contains(w)) return;
        remove(w);
        changed.run();
    }

    /** @param level RadarContract.LEVEL_... */
    void tell(Sides sides, int side, int level, String text, boolean sound, long now) {
        boolean lost = false;
        for (Watcher w : new ArrayList<>(all)) {
            try {
                w.tell(sides, side, level, text, sound, now);
            } catch (RemoteException | RuntimeException e) {
                remove(w);
                lost = true;
            }
        }
        if (lost) changed.run();
    }

    /** The service ends; its binder may live on. */
    void end() {
        ended = true;
        for (Watcher w : new ArrayList<>(all)) remove(w);
    }

    /** @param p where the source of the warning looks; null when that is not known */
    static int side(Place p) {
        if (p == null) return RadarContract.SIDE_UNKNOWN;
        switch (p) {
            case FRONT: return RadarContract.SIDE_FRONT;
            case REAR: return RadarContract.SIDE_REAR;
            case LEFT: return RadarContract.SIDE_LEFT;
            case RIGHT: return RadarContract.SIDE_RIGHT;
            default: return RadarContract.SIDE_UNKNOWN;
        }
    }
}
