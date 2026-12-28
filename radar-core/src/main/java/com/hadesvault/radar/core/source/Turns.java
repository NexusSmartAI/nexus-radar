/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import java.util.HashMap;
import java.util.Map;

/**
 * Which source may use the one worker next. The source that waited longest goes first; one that gives no pictures now
 * does not hold up the others. The pace comes from {@link RateControl}. Any thread.
 */
public final class Turns {
    /** A source that offered nothing for so long is not waited for. */
    static final long SILENT_MS = 500;

    private static final class Queue {
        long offeredMs;
        long servedMs = Long.MIN_VALUE;
    }

    private final RateControl rate = new RateControl();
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

    /** Asks for a turn, after {@link #offered}. After true, {@link #finished} must follow. */
    public synchronized boolean due(String id, long now) {
        Queue mine = queues.get(id);
        if (mine == null) return false; // Removed in this moment.
        if (!rate.due(now)) return false;
        for (Queue q : queues.values()) {
            if (q != mine && q.servedMs < mine.servedMs && now - q.offeredMs <= SILENT_MS) return false;
        }
        mine.servedMs = now;
        return true;
    }

    public synchronized void finished(long startMs, long endMs) {
        rate.finished(startMs, endMs);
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
