/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.road;

import com.hadesvault.radar.core.GreyStore;
import com.hadesvault.radar.core.car.Attention;
import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.feature.Thresholds;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.RawFrame;
import com.hadesvault.radar.core.source.SourceConfig;

import java.util.function.LongSupplier;

/**
 * Looks for the lines of the own lane in the front view of the recorder, only while the car drives forward and somebody uses
 * them. {@link #take} is for the thread of the source, {@link #look} for the worker; a picture is dropped while the last one is
 * worked on. Takes no memory after the first look.
 */
public final class RoadWatch {
    /** On a car park and in a yard lines mean something else. */
    static final int LEAST_KMH = 20;
    /** The warning needs to know the lane for some seconds before the speed from which on it speaks. */
    static final int WARN_KMH = Thresholds.LANE_MIN - 10;
    /** Not more often than this, and so many times the work as rest: at most a twentieth of one processor core. */
    static final long EACH_MS = 200;
    private static final int REST = 19;

    /** In ms; measures the work. */
    private final LongSupplier clock;
    private final GreyStore<Rows> store = new GreyStore<>(Rows::new);
    private volatile long nextMs = Long.MIN_VALUE;
    /** The result; whoever reads or writes it holds its lock. */
    private final RoadMarks marks = new RoadMarks();

    /** The part of a picture with the road, see {@link GreyStore}. */
    private static final class Rows {
        /** Memory only when the car drives. */
        byte[] grey;
        long takenMs, startMs, readMs;
    }

    /** For the worker, after take(). */
    private volatile Rows rows;
    // Worker only.
    private GroundView view;
    private LineFinder finder;
    private final LaneWatch lanes = new LaneWatch();
    private final LaneCross cross = new LaneCross();

    /** @return null for every other view: only the lens and the place of this one are known */
    public static RoadWatch of(SourceConfig c, LongSupplier clock) {
        return c.isRecorder() && c.place == Place.FRONT ? new RoadWatch(clock) : null;
    }

    private RoadWatch(LongSupplier clock) {
        this.clock = clock;
    }

    /** Any thread. */
    public void copyTo(RoadMarks to) {
        synchronized (marks) {
            to.copy(marks);
        }
    }

    /**
     * Driving forward, as far as anybody knows, and the lines are of use.
     *
     * @param shown the view stands large on the live page
     * @param warns the warning is switched on
     */
    static boolean wanted(Motion m, boolean reversing, boolean shown, boolean warns) {
        if (reversing || !m.known() || m.choice == Motion.Choice.REVERSING) return false;
        return shown && m.kmh >= LEAST_KMH || warns && m.kmh >= WARN_KMH;
    }

    /** @return true when the picture was read; then {@link #look} or {@link #drop} must follow */
    public boolean take(RawFrame frame, Motion motion, boolean reversing, boolean shown, boolean warns, long now) {
        if (!wanted(motion, reversing, shown, warns)) {
            synchronized (marks) {
                marks.left.seen = marks.right.seen = false;
            }
            return false;
        }
        // In a smaller picture a line is too thin.
        if (now < nextMs || frame.width() != GroundView.FROM_W || frame.height() != GroundView.FROM_H) return false;
        Rows r = store.fill(now);
        if (r == null) return false;
        boolean read = false;
        try {
            long start = clock.getAsLong();
            // From the time when it was due, else the wait for the next picture would make each step longer.
            nextMs = nextMs < now - EACH_MS ? now + EACH_MS : Math.max(nextMs + EACH_MS, now + EACH_MS / 2);
            if (r.grey == null) r.grey = new byte[GroundView.FROM_W * (GroundView.BOTTOM - GroundView.TOP)];
            read = frame.greyRows(r.grey, GroundView.TOP, GroundView.BOTTOM);
            r.takenMs = frame.takenMs() > 0 ? frame.takenMs() : now;
            r.startMs = now;
            r.readMs = clock.getAsLong() - start;
            read &= store.hand(r);
            if (read) rows = r;
            return read;
        } finally {
            if (!read) store.free(r);
        }
    }

    public void drop() {
        store.free(rows);
    }

    /** @param signal where the driver wants to go @return the time that reading and looking took, in ms */
    public long look(Attention signal) {
        long start = clock.getAsLong();
        Rows r = rows;
        long startMs = r.startMs;
        try {
            if (view == null) {
                view = new GroundView();
                finder = new LineFinder();
            }
            view.down(lanes.down);
            view.fill(r.grey);
            finder.look(view.ground);
            lanes.look(finder, startMs);
            Place now = cross.look(lanes, signal, startMs);
            synchronized (marks) {
                mark(lanes.left, r, marks.left);
                mark(lanes.right, r, marks.right);
                marks.lookMs = startMs;
                if (now != null) {
                    marks.crossed = now;
                    marks.crossedMs = startMs;
                    marks.number++;
                }
            }
            long took = r.readMs + clock.getAsLong() - start;
            nextMs = Math.max(nextMs, startMs + took * (1 + REST));
            return took;
        } finally {
            store.free(r);
        }
    }

    private void mark(LaneWatch.Line l, Rows r, RoadMarks.Mark to) {
        to.seen = l != null;
        if (l == null) return;
        to.seenMs = r.takenMs - (r.startMs - l.lastMs);
        for (int i = 0; i < RoadMarks.POINTS; i++) {
            float ahead = l.near + (l.far - l.near) * i / (RoadMarks.POINTS - 1);
            view.project(l.at(ahead), ahead);
            to.points[2 * i] = view.x;
            to.points[2 * i + 1] = view.y;
        }
    }
}
