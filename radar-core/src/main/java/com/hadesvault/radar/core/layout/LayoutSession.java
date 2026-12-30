/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.layout;

import com.hadesvault.radar.core.detect.LensShape;

/**
 * Watches one video for a while and proposes how its picture is divided. The pictures go to two finders in turns, and only
 * when both say the same, and are sure of it, it counts as found. Else the user is asked, with the best guess as the first
 * answer. Runs only while the user sets Radar up. One thread hands over the pictures; the results may be read by any.
 */
public final class LayoutSession {
    public enum State {
        LOOKING,
        /** Found; the user only has to look at it and say yes. */
        FOUND,
        /** Not sure, or the picture is too small: the user has to say how the picture is divided. */
        ASK,
        /** Too dark to see anything: again by day. */
        DARK
    }

    /** Pictures for an answer, and for giving up. */
    static final int LEAST = 16, MOST = 40;
    /** Pictures that lie so far apart show another place, when the car drives. */
    static final long APART_MS = 1500;
    /** From the first to the second picture of a pair. */
    static final long PAIR_MS = 120, LONGEST_PAIR_MS = 400;
    private static final int FIRST_GUESS = 6;

    private final LayoutFinder[] finders = {new LayoutFinder(), new LayoutFinder()};
    private MoveSense sense;
    private Layout guess;
    private long takenMs = Long.MIN_VALUE / 2;
    private boolean pairOpen;
    private int width;
    private int height;
    private State state = State.LOOKING;
    /** Of the pictures that were looked at. */
    private String series = "";

    /**
     * Which video the next pictures are from. Another one can be from another camera, also with the same size, so all begins
     * again; a choice that was made before still belongs to the old one.
     */
    public synchronized void video(String series) {
        if (this.series.equals(series)) return;
        this.series = series;
        width = height = 0;
        state = State.LOOKING;
        takenMs = Long.MIN_VALUE / 2;
        restart();
    }

    private void restart() {
        finders[0] = new LayoutFinder();
        finders[1] = new LayoutFinder();
        sense = null;
        guess = null;
        pairOpen = false;
    }

    /** Whether the next picture is needed; reading one costs time. */
    public synchronized boolean wants(long now) {
        if (state != State.LOOKING) return false;
        long since = now - takenMs;
        return since >= APART_MS || pairOpen && since >= PAIR_MS && since <= LONGEST_PAIR_MS;
    }

    /**
     * Only after {@link #wants}.
     *
     * @param forward the car surely drives forward; else the movement tells nothing about the sides
     */
    public synchronized void picture(Luma p, long now, boolean forward) {
        if (!wants(now)) return;
        if (p.width() < LayoutFinder.LEAST_W || p.height() < LayoutFinder.LEAST_H) {
            guess = null;
            state = State.ASK;
            return;
        }
        if (width != p.width() || height != p.height()) {
            // Another video. What was seen before belongs to the old one.
            restart();
            width = p.width();
            height = p.height();
        }
        if (pairOpen && now - takenMs <= LONGEST_PAIR_MS) {
            pairOpen = false;
            if (forward) sense.second(p);
            return;
        }
        takenMs = now;
        LayoutFinder f = finders[0].pictures() <= finders[1].pictures() ? finders[0] : finders[1];
        f.add(p);
        int seen = pictures();
        Layout l = seen >= FIRST_GUESS ? finders[0].find() : null;
        if (l != null) {
            if (guess == null || !guess.sameParts(l)) sense = new MoveSense(l);
            guess = l;
        }
        pairOpen = forward && sense != null;
        if (pairOpen) sense.first(p);
        if (seen >= LEAST && seen % 2 == 0) judge(seen);
    }

    private void judge(int seen) {
        Layout a = finders[0].find();
        Layout b = finders[1].find();
        boolean same = a != null && b != null && a.sameParts(b) && a.views.equals(b.views);
        if (same && a.isSure() && b.isSure()) {
            state = State.FOUND;
        } else if (seen >= MOST) {
            state = a == null && b == null ? State.DARK : State.ASK;
        } else {
            return;
        }
        Layout best = a == null ? b : b == null ? a : a.sure >= b.sure ? a : b;
        if (best != null && (guess == null || !guess.sameParts(best))) sense = null;
        guess = best;
    }

    public synchronized State state() {
        return state;
    }

    public synchronized int pictures() {
        return finders[0].pictures() + finders[1].pictures();
    }

    /** From 0 to 1, for a bar on the screen. */
    public synchronized float progress() {
        return state != State.LOOKING ? 1 : Math.min(1, (float) pictures() / LEAST);
    }

    /** What the user sees first: found, or only the best guess. Null while looking and when it was too dark. */
    public synchronized LayoutChoice proposal() {
        if (state == State.LOOKING || guess == null) return null;
        return with(new LayoutChoice(guess, sense));
    }

    /** The user has said how the picture is divided. */
    public synchronized LayoutChoice divided(int columns, int rows) {
        return divided(Layout.grid(columns, rows));
    }

    /** The same with borders that need not lie evenly. */
    public synchronized LayoutChoice divided(Layout l) {
        return with(new LayoutChoice(l, guess != null && guess.views.equals(l.views) ? sense : null));
    }

    private LayoutChoice with(LayoutChoice c) {
        c.of(series, width, height);
        for (LayoutChoice.View v : c.views) {
            boolean round = v.part.even() && finders[0].roundPicture(v.part) && finders[1].roundPicture(v.part);
            c.lens(v, round ? LensShape.FISHEYE : LensShape.NORMAL);
        }
        return c;
    }

    /** Size of the picture of the video, 0 before the first. */
    public synchronized int width() {
        return width;
    }

    public synchronized int height() {
        return height;
    }
}
