/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import java.util.HashMap;
import java.util.Map;

/**
 * Which source may use the one worker next. The source that waited longest goes first; one that gives no pictures now
 * does not hold up the others. The view that stands large on the screen may come in between, so that its boxes stay on the
 * things; each second turn at the most, and the others lose nothing by it. The pace comes from {@link RateControl}. Any thread.
 */
public final class Turns {
    /** A source that offered nothing for so long is not waited for. */
    static final long SILENT_MS = 500;

    private static final class Queue {
        long offeredMs;
        long servedMs = Long.MIN_VALUE;
    }

    /** Of one processor core: it is needed again and again for each view, so that boxes can follow, but the detector needs more. */
    private static final float DUTY = 0.4f;

    private final RateControl rate = new RateControl(DUTY);
    /** Only for the turns in between. */
    private final RateControl between = new RateControl(0.2f);
    private String watched;
    /** The present turn, or the last one, is one in between. */
    private boolean extra;
    private final Map<String, Queue> queues = new HashMap<>();

    /** The source has a picture now, whether or not the worker is free. */
    public synchronized void offered(String id, long now) {
        Queue mine = queues.get(id);
        if (mine == null) {
            mine = new Queue();
            queues.put(id, mine);
        }
        mine.offeredMs = now;
    }

    /** @param id the view that stands large on the screen, or null */
    public synchronized void watched(String id) {
        watched = id;
    }

    /** Asks for a turn, after {@link #offered}. After true, {@link #finished} must follow. */
    public synchronized boolean due(String id, long now) {
        Queue mine = queues.get(id);
        if (mine == null) return false; // Removed in this moment.
        if (id.equals(watched) && !extra && between.due(now)) {
            extra = true;
            return true;
        }
        if (!rate.due(now)) return false;
        for (Queue q : queues.values()) {
            if (q != mine && q.servedMs < mine.servedMs && now - q.offeredMs <= SILENT_MS) return false;
        }
        mine.servedMs = now;
        extra = false;
        return true;
    }

    public synchronized void finished(long startMs, long endMs) {
        if (extra) {
            between.finished(startMs, endMs);
            return;
        }
        int among = 0;
        for (Queue q : queues.values()) if (startMs - q.offeredMs <= SILENT_MS) among++;
        rate.finished(startMs, endMs, among);
    }

    public synchronized void remove(String id) {
        queues.remove(id);
    }

    /** See {@link RateControl#stallMs}. */
    public long stallMs() {
        return rate.stallMs();
    }

    /** Average time for one picture in ms, 0 before the first. */
    public long averageMs() {
        return rate.averageMs();
    }
}
