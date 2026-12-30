/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import com.hadesvault.radar.core.Nap;
import com.hadesvault.radar.core.car.Attention;
import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.feature.Thresholds;
import com.hadesvault.radar.core.source.Place;

import java.util.HashMap;
import java.util.Map;

/**
 * Which view the detector looks at next, and when. Each view has a wanted time between two looks, from its place, the
 * speed, and what is known to be there. The one that is most behind its time goes first. The view that matters most, see
 * {@link Attention#first}, is always wanted several times as often as any other, also when something moves everywhere. After {@link #LONGEST_MS} a view
 * goes before all others that are not so late, so none is forgotten. On a slow player all are always so late; then the first
 * one still gets at least every second look. Between the looks the detector rests, so that Radar
 * leaves most of the processor to the other apps. Any thread.
 */
public final class LookPlan {
    /** No view waits longer, as long as the player is fast enough for that. */
    public static final long LONGEST_MS = 1200;
    /** A view that offered nothing for so long is not waited for. Pictures of the recorder can come in bursts. */
    static final long SILENT_MS = 1500;
    /** More looks in a second would bring nothing. */
    static final long LEAST_CYCLE_MS = 100;
    /** Share of all cores that the whole of Radar may use while it looks and rests. */
    static final float SHARE = 0.4f;
    private static final long LEAST_REST_MS = 10;
    private static final long MOST_REST_MS = 1500;
    /** So long a movement or a thing makes a view more important. */
    private static final long NEWS_MS = 1500;
    /** The view that stands large on the live page. */
    static final long WATCHED_MS = 300;
    private static final long NEVER = Long.MIN_VALUE / 2;

    private static final class View {
        final String id;
        Place place = Place.FRONT;
        long offeredMs = NEVER;
        long lookedMs = NEVER;
        long movedMs = NEVER;
        /** 0 nothing, 1 something, 2 something near. */
        int things;

        View(String id) {
            this.id = id;
        }
    }

    private final int cores;
    private final Map<String, View> views = new HashMap<>();
    private Motion motion = Motion.UNKNOWN;
    private boolean reversing;
    private Attention attention = Attention.NONE;
    private String watched;
    private long nextMs = NEVER;
    private float averageMs;
    /** The view of the last look. */
    private View latest;

    public LookPlan(int cores) {
        this.cores = Math.max(1, cores);
    }

    /** @param reversing said by the car or by the driver */
    public synchronized void motion(Motion m, boolean reversing) {
        motion = m;
        this.reversing = reversing || m.choice == Motion.Choice.REVERSING;
    }

    /** What the driver is about to do. */
    public synchronized void attention(Attention now) {
        attention = now;
    }

    /** @param id the view that stands large on the live page, or null */
    public synchronized void watched(String id) {
        watched = id;
    }

    /** The view has a picture now, whether or not the detector is free. */
    public synchronized void offered(String id, Place place, long now) {
        View v = views.computeIfAbsent(id, View::new);
        v.place = place;
        v.offeredMs = now;
    }

    /** Asks for a turn, after {@link #offered}. After true, {@link #finished} must follow. */
    public synchronized boolean due(String id, long now) {
        View mine = views.get(id);
        if (mine == null || now < nextMs) return false;
        float want = want(mine, now);
        if (want < 1) return false;
        for (View v : views.values()) {
            if (v != mine && now - v.offeredMs <= SILENT_MS && want(v, now) > want) return false;
        }
        mine.lookedMs = now;
        latest = mine;
        return true;
    }

    /** 1: just due. Above 1000: too late already, then only the waiting time counts. */
    private float want(View v, long now) {
        long waited = now - v.lookedMs;
        // A view that has just come has no pace yet, so it waits like the others.
        if (v != latest && first(v) && v.lookedMs != NEVER && waited >= wanted(v, now)) return 2_000_000;
        if (waited >= LONGEST_MS) return 1000 + Math.min(waited, 1_000_000);
        return (float) waited / wanted(v, now);
    }

    /** Wanted time between two looks. For the first view it can be shorter than a look: then it gets about every second one. */
    private long wanted(View v, long now) {
        long ms = own(v, now);
        if (!first(v)) return ms;
        // Behind the car nobody else looks; with a signal the way ahead stays important too.
        int lead = reversing ? 3 : 2;
        for (View o : views.values()) {
            if (!first(o) && now - o.offeredMs <= SILENT_MS) ms = Math.min(ms, own(o, now) / lead);
        }
        return ms;
    }

    private boolean first(View v) {
        return v.place == (reversing ? Place.REAR : attention.first());
    }

    /** Without a look at the other views. */
    private long own(View v, long now) {
        float ms = attention.wanted(v.place, base(v.place));
        if (v.id.equals(watched)) ms = Math.min(ms, WATCHED_MS);
        if (v.things == 2) ms *= 0.5f;
        else if (v.things == 1) ms *= 0.7f;
        if (now - v.movedMs <= NEWS_MS) ms *= 0.5f;
        return (long) Math.max(LEAST_CYCLE_MS, ms);
    }

    private long base(Place p) {
        if (p == Place.INSIDE) return LONGEST_MS;
        if (reversing) return p == Place.REAR ? 250 : p == Place.FRONT ? 1000 : 400;
        if (!motion.known()) return 500;
        if (motion.kmh <= Thresholds.STANDING_MAX) return 700;
        if (motion.kmh <= Thresholds.GAP_MIN) return p == Place.FRONT ? 350 : 500;
        return p == Place.FRONT ? 250 : 600;
    }

    /** What the last look has shown. */
    public synchronized void found(String id, boolean any, boolean near) {
        View v = views.get(id);
        if (v != null) v.things = near ? 2 : any ? 1 : 0;
    }

    /** Something changes in this view while the car stands. */
    public synchronized void moved(String id, long now) {
        View v = views.get(id);
        if (v != null) v.movedMs = now;
    }

    /** @param cpuMs what all threads of the app have worked meanwhile; below 0 when not known */
    public synchronized void finished(long startMs, long endMs, long cpuMs, int threads) {
        long took = Nap.took(startMs, endMs, averageMs);
        // React to getting slower at once and to getting faster slowly.
        averageMs += (took - averageMs) * (averageMs == 0 ? 1 : took > averageMs ? 0.5f : 0.1f);
        long work = cpuMs >= 0 ? cpuMs : took * threads;
        long cycle = Math.max(LEAST_CYCLE_MS, (long) (work / (cores * SHARE)));
        nextMs = endMs + Math.max(LEAST_REST_MS, Math.min(MOST_REST_MS, cycle - took));
    }

    public synchronized void remove(String id) {
        views.remove(id);
    }

    /** With so many views an answer for each of them comes sooner than this; else something is wrong. */
    public synchronized long stallMs(int count) {
        return LONGEST_MS + 800 + (long) (averageMs * 2 * Math.max(1, count));
    }

    /** Average time for one look in ms, 0 before the first. */
    public synchronized long averageMs() {
        return Math.round(averageMs);
    }
}
