/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.client;

/**
 * The rules of the connection to Radar, without Android classes: when to bind, open, close, cover and try again.
 * One thread only.
 */
final class PanelLink {
    /** What the rules want to have done. */
    interface Actions {
        /** @return false when Radar is not installed or cannot be bound */
        boolean bind();

        void unbind();

        void open(int width, int height);

        void resize(int width, int height);

        /** Must call {@link PanelLink#onClosed()} when Radar has answered, but not during this call. */
        void close();

        /** Hides or shows the view with the picture. An old picture must not be taken for a live one. */
        void cover(boolean on);

        void state(int state);

        void alert(int level, String text);

        void detection(int detection);

        void setUp(int setUp);

        /** Calls {@link PanelLink#onTime()} after this time; replaces an earlier wish. */
        void later(long ms);
    }

    static final long SILENCE_MS = 3000;
    private static final long FIRST_PAUSE_MS = 1000;
    private static final long LONGEST_PAUSE_MS = 30_000;
    /** After such a time without an end of Radar's process, an end counts as the first one again. */
    static final long STEADY_MS = 60_000;

    private final Actions actions;
    private boolean started;
    private boolean bound;
    private boolean connected;
    private boolean surface;
    private boolean opened;
    private boolean closing;
    private boolean covered = true;
    private int width;
    private int height;
    private int state = RadarPanel.STATE_CONNECTING;
    private int level = RadarContract.LEVEL_NONE;
    private long heardMs;
    private long pauseMs = FIRST_PAUSE_MS;
    /** The pause after an end of Radar's process. It stays when the panel is stopped and started. */
    private long endPauseMs = FIRST_PAUSE_MS;
    private long connectedMs;
    /** Not before this time; 0 when nothing has to wait. */
    private long nextMs;

    PanelLink(Actions actions) {
        this.actions = actions;
    }

    void start(long now) {
        if (started) return;
        started = true;
        pauseMs = FIRST_PAUSE_MS;
        nextMs = 0;
        state = -1; // The first state is always told.
        bind(now);
    }

    void stop() {
        if (!started) return;
        started = false;
        close();
        cover(true);
        unbind();
    }

    void onConnected(long now) {
        if (!bound) return;
        connected = true;
        connectedMs = now;
        open(now);
    }

    /**
     * Radar's process has ended, by a fault or because Android needed the memory, or this connection will never work again.
     * Android would start the process again at once, and again after each fault. So let it go and come back after a pause,
     * which grows when it ends again soon.
     */
    void onEnded(long now) {
        if (!bound) return;
        if (connected && now - connectedMs >= STEADY_MS) endPauseMs = FIRST_PAUSE_MS;
        opened = false;
        cover(true);
        unbind();
        nextMs = now + endPauseMs;
        actions.later(endPauseMs);
        endPauseMs = Math.min(LONGEST_PAUSE_MS, endPauseMs * 2);
        tell(RadarPanel.STATE_ENDED);
    }

    void onSurface(int w, int h, long now) {
        boolean same = surface && w == width && h == height;
        surface = true;
        width = w;
        height = h;
        if (!opened) open(now);
        else if (!same) actions.resize(w, h);
    }

    void onSurfaceGone() {
        surface = false;
        close();
    }

    void onClosed(long now) {
        closing = false;
        if (!started || !connected) return;
        open(now);
    }

    void onState(int told, long now) {
        if (!opened) return; // Late, from before.
        heardMs = now;
        if (told == RadarContract.STATE_NOT_APPROVED) {
            opened = false;
            cover(true); // The last picture would stay on the surface.
        } else if (told == RadarContract.STATE_CLOSED) {
            opened = false;
            pause(now);
            cover(true);
        } else {
            pauseMs = FIRST_PAUSE_MS;
        }
        tell(told);
    }

    void onAlert(int newLevel, String text) {
        if (!opened) return;
        level = newLevel;
        actions.alert(newLevel, text == null ? "" : text);
    }

    void onDetection(int detection) {
        if (opened) actions.detection(detection);
    }

    void onSetUp(int setUp) {
        if (opened) actions.setUp(setUp);
    }

    /** The user has answered Radar's question. */
    void approved(long now) {
        open(now);
    }

    void onTime(long now) {
        if (!started) return;
        if (nextMs != 0) {
            if (now < nextMs) {
                actions.later(nextMs - now);
                return;
            }
            nextMs = 0;
            if (!bound) bind(now);
            else open(now);
            return;
        }
        if (!opened) return;
        // A stopped Radar does not repeat its state.
        if (state != RadarContract.STATE_STOPPED && now - heardMs > SILENCE_MS) {
            tell(RadarContract.STATE_NO_PICTURE);
            cover(true);
            close(); // Radar hangs. When it answers again, onClosed() opens the panel again.
            return;
        }
        actions.later(1000);
    }

    boolean opened() {
        return opened;
    }

    private void bind(long now) {
        bound = actions.bind();
        tell(bound ? RadarPanel.STATE_CONNECTING : RadarPanel.STATE_NOT_INSTALLED);
        if (!bound) pause(now);
    }

    private void unbind() {
        if (bound) actions.unbind();
        bound = false;
        connected = false;
    }

    private void open(long now) {
        if (!started || !connected || opened || closing || nextMs != 0) return;
        cover(false); // Without a visible view there is no surface. It can come during this call.
        if (!surface || opened) return;
        opened = true;
        heardMs = now;
        actions.open(width, height);
        actions.later(1000);
    }

    private void close() {
        if (!opened) return;
        opened = false;
        closing = true;
        quiet();
        actions.close();
    }

    private void pause(long now) {
        nextMs = now + pauseMs;
        actions.later(pauseMs);
        pauseMs = Math.min(LONGEST_PAUSE_MS, pauseMs * 2);
    }

    private void cover(boolean on) {
        if (covered == on) return;
        covered = on;
        actions.cover(on);
    }

    private void tell(int now) {
        if (now != RadarContract.STATE_LIVE && now != RadarContract.STATE_NO_PICTURE) quiet();
        if (state == now) return;
        state = now;
        actions.state(now);
    }

    /** An alert from before must not stay. */
    private void quiet() {
        if (level == RadarContract.LEVEL_NONE) return;
        level = RadarContract.LEVEL_NONE;
        actions.alert(level, "");
    }
}
