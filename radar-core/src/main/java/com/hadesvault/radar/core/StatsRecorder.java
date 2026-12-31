/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

/**
 * The part of {@link Stats} about the recorder's video. Long pauses in the file and in its pictures: the recorder has lost
 * pictures. Only in the file: it writes in bursts. In neither, and pictures were too old: Radar was late. Any thread.
 */
public final class StatsRecorder {
    /** Longer than between any two pictures of a recorder that works. */
    private static final int PAUSE_MS = 200;
    private static final int[] LONG_MS = {500, 1000, 3000, 10_000};

    private final Stats.Times grows = new Stats.Times();
    private final int[] longer = new int[LONG_MS.length];
    private final Map<String, Long> states = new TreeMap<>();
    private long bytes;
    private long lostMs;
    private long lostMost;
    private int tooOld;
    private long readMs;
    private long scanMs;
    private long openMs;
    private long freeMb = -1;
    private boolean copied;

    /** The video has grown. @param gapMs since the time before, below 0 when nobody knows */
    public synchronized void grew(int bytes, long gapMs) {
        this.bytes += bytes;
        if (gapMs < 0) return;
        grows.add(gapMs);
        for (int i = 0; i < longer.length; i++) if (gapMs > LONG_MS[i]) longer[i]++;
    }

    /** Between two pictures, by their own times. */
    public synchronized void pictures(long gapMs) {
        if (gapMs <= PAUSE_MS) return;
        lostMs += gapMs;
        lostMost = Math.max(lostMost, gapMs);
    }

    /** A picture was left out because of its age. */
    public synchronized void tooOld() {
        tooOld++;
    }

    /** So long one call to the stick has lasted, like the next two. */
    public synchronized void read(long ms) {
        readMs = Math.max(readMs, ms);
    }

    public synchronized void scan(long ms) {
        scanMs = Math.max(scanMs, ms);
    }

    public synchronized void open(long ms) {
        openMs = Math.max(openMs, ms);
    }

    public synchronized void free(long bytes) {
        if (bytes >= 0) freeMb = bytes >> 20;
    }

    /** The app around Radar was copying to the stick at the end of the minute. */
    synchronized void copied() {
        copied = true;
    }

    /** @param what a fixed word */
    public synchronized void state(String what, long ms) {
        states.merge(what, ms, Long::sum);
    }

    /** Nothing at all without a recorder. */
    synchronized void write(StringBuilder b, long tookMs) {
        if (states.isEmpty() && bytes == 0) return;
        b.append(",\"rec\":{\"kb_s\":").append(bytes * 1000 / 1024 / tookMs);
        grows.writeThree(b, "grow_gap_ms");
        b.append(",\"grow_gaps\":[");
        for (int i = 0; i < longer.length; i++) b.append(i == 0 ? "" : ",").append(longer[i]);
        b.append("],\"pts_gap_ms\":[").append(lostMost).append(',').append(lostMs).append(']');
        b.append(",\"too_old\":").append(tooOld);
        b.append(",\"read_ms\":").append(readMs).append(",\"scan_ms\":").append(scanMs).append(",\"open_ms\":").append(openMs);
        if (freeMb >= 0) b.append(",\"free_mb\":").append(freeMb);
        if (copied) b.append(",\"copy\":1");
        b.append(",\"state_s\":{");
        String next = "";
        for (Map.Entry<String, Long> e : states.entrySet()) {
            b.append(next).append('"').append(e.getKey()).append("\":").append((e.getValue() + 500) / 1000);
            next = ",";
        }
        b.append("}}");
    }

    synchronized void clear() {
        grows.clear();
        Arrays.fill(longer, 0);
        states.clear();
        bytes = lostMs = lostMost = readMs = scanMs = openMs = 0;
        tooOld = 0;
        freeMb = -1;
        copied = false;
    }
}
