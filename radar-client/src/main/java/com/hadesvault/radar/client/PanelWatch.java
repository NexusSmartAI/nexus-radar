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

/**
 * Hears the warnings of the built-in Radar without a picture, and carries its sound switch. Only for the launcher that Radar is
 * built into. It never binds again by itself: with a connection that stays, Android would start an ended Radar at once, each
 * time. Main thread only; the listener is called there too.
 */
public final class PanelWatch {
    public interface Listener {
        void onConnected();

        /** The connection is gone, and this class has let it go. */
        void onEnded();

        void onWarning(int side, int level, String text);

        void onSound(boolean on);

        /** Each value is one of RadarContract.WATCH_... */
        void onWatched(int front, int rear, int left, int right);
    }

    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Connection connection;
    private Events events;
    private IRadarPanel panel;

    public PanelWatch(Context c, Listener listener) {
        context = c.getApplicationContext();
        this.listener = listener;
    }

    /** @return false when Radar cannot be bound */
    public boolean bind() {
        unbind();
        Connection c = new Connection();
        connection = c;
        boolean done = false;
        try {
            done = context.bindService(new Intent(RadarContract.ACTION_PANEL).setPackage(context.getPackageName()), c,
                    RadarPanel.bindFlags(Build.VERSION.SDK_INT));
        } catch (SecurityException e) {
            // Then there is no built-in Radar.
        }
        if (!done) unbind(); // Android wants this also after an answer of false.
        return done;
    }

    public void unbind() {
        Connection c = connection;
        IRadarPanel p = panel;
        Events e = events;
        connection = null;
        panel = null;
        events = null;
        try {
            if (p != null && e != null) p.unwatch(e);
        } catch (RemoteException | RuntimeException gone) {
            // Radar has ended.
        }
        try {
            if (c != null) context.unbindService(c);
        } catch (IllegalArgumentException never) {
            // It was never bound.
        }
    }

    /** Radar saves it and answers with onSound(). Without a connection nothing happens. */
    public void sound(boolean on) {
        try {
            if (panel != null) panel.sound(on);
        } catch (RemoteException | RuntimeException e) {
            // The connection will tell that Radar has ended.
        }
    }

    private void ended(Connection c) {
        if (connection != c) return;
        panel = null;
        unbind();
        listener.onEnded();
    }

    private final class Connection implements ServiceConnection {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            if (connection != this) return;
            panel = IRadarPanel.Stub.asInterface(service);
            events = new Events();
            try {
                panel.watch(events);
            } catch (RemoteException | RuntimeException e) {
                ended(this);
                return;
            }
            listener.onConnected();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            ended(this);
        }

        @Override
        public void onBindingDied(ComponentName name) {
            ended(this);
        }

        @Override
        public void onNullBinding(ComponentName name) {
            ended(this);
        }
    }

    /** Called on threads of the system. Late calls of an older connection are dropped. */
    private final class Events extends IRadarPanelEvents.Stub {
        private void tell(Runnable r) {
            main.post(() -> {
                if (events == this) r.run();
            });
        }

        @Override
        public void onWarning(int side, int level, String text) {
            tell(() -> listener.onWarning(side, level, text));
        }

        @Override
        public void onSound(boolean on) {
            tell(() -> listener.onSound(on));
        }

        @Override
        public void onWatched(int front, int rear, int left, int right) {
            tell(() -> listener.onWatched(front, rear, left, right));
        }

        // The rest belongs to a panel with a picture.

        @Override
        public void onState(int state) {
        }

        @Override
        public void onAlert(int level, String text) {
        }

        @Override
        public void onDetection(int detection) {
        }

        @Override
        public void onSetUp(int setUp) {
        }
    }
}
