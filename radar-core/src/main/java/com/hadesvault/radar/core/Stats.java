/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Collects how fast Radar works, for one line of numbers each minute; see {@link StatsFile}. It holds numbers and fixed words
 * only: no pictures, no places, nothing that was seen. Any thread; every call is short.
 */
public final class Stats {
    /** So many values for each number in a minute; of more, each second one counts, and so on. */
    private static final int ROOM = 512;
    private static final int MAX_EVENTS = 40;
    private static final Stats ONE = new Stats();

    /** What the process uses. Read once a minute. */
    static final class Usage {
        /** Time that all threads together have worked, in ms. */
        long cpuMs;
        long javaKb;
        long nativeKb;
        int threads;
    }

    /** Many times in ms; keeps the middle and the longest. */
    private static final class Times {
        private final int[] all = new int[ROOM];
        private int count;
        private int step = 1;
        private int skipped;
        private int worst;

        void add(long ms) {
            int v = (int) Math.max(0, Math.min(Integer.MAX_VALUE, ms));
            worst = Math.max(worst, v);
            if (++skipped < step) return;
            skipped = 0;
            if (count == ROOM) {
                for (int i = 0; i < ROOM / 2; i++) all[i] = all[i * 2 + 1];
                count = ROOM / 2;
                step *= 2;
            }
            all[count++] = v;
        }

        void write(StringBuilder b, String name) {
            if (count == 0) return;
            int[] sorted = Arrays.copyOf(all, count);
            Arrays.sort(sorted);
            b.append(",\"").append(name).append("\":[").append(sorted[count / 2]).append(',').append(worst).append(']');
        }

        void clear() {
            count = skipped = worst = 0;
            step = 1;
        }
    }

    private static final class View {
        int pictures;
        int looks;
        final Times age = new Times();
        final Times answer = new Times();
    }

    private final Map<String, View> views = new TreeMap<>();
    private final Times runs = new Times();
    private final Times roads = new Times();
    private final List<String> events = new ArrayList<>();
    private String kind = "";
    private String way = "";
    private long sinceMs;
    private long cpuMs;
    private long hiddenMs = -1;
    private String lastView;
    private long lastTaken;

    Stats() {
    }

    public static Stats get() {
        return ONE;
    }

    /** Radar begins to run. Events from before stay, for example of the set-up. */
    synchronized void begin(long now, long cpu) {
        clear();
        sinceMs = now;
        cpuMs = cpu;
    }

    private void clear() {
        views.clear();
        runs.clear();
        roads.clear();
        hiddenMs = -1;
        lastView = null;
    }

    private View view(String name) {
        View v = views.get(name);
        if (v == null) views.put(name, v = new View());
        return v;
    }

    // --- Sources

    /** "recorder", "camera", "screen", or several. */
    public synchronized void source(String kind) {
        this.kind = kind;
    }

    /** A new picture of this view was there, whether it was used or not. */
    public synchronized void picture(String view) {
        view(view).pictures++;
    }

    /** The detection or the search for movement has taken this picture, which was so old. @param detected the detection */
    public synchronized void used(String view, long ageMs, long takenMs, boolean detected) {
        view(view).age.add(ageMs);
        if (!detected) return;
        lastView = view;
        lastTaken = takenMs;
    }

    /** The most that can be missing in all ages, or -1: not known. */
    public synchronized void hidden(long ms) {
        hiddenMs = ms;
    }

    // --- Detector

    /** How the detector works, for example "cpu 2 threads 416x416". A change is an event. */
    public synchronized void way(String now) {
        if (now.equals(way)) return;
        if (!way.isEmpty()) event("way: " + now);
        way = now;
    }

    /** One look of the detector is over. @param takenMs time of its picture, or 0 when nobody knows it */
    public synchronized void answer(String view, long runMs, long takenMs, long now) {
        runs.add(runMs);
        if (view == null) return;
        View v = view(view);
        v.looks++;
        if (takenMs > 0) v.answer.add(now - takenMs);
    }

    /** The same for an engine that looks at one picture after the other: it was the last one that the detection has taken. */
    synchronized void answer(long runMs, long now) {
        answer(lastView, runMs, lastTaken, now);
    }

    // --- Both

    /** One look for the lines of the lane is over. */
    public synchronized void road(long runMs) {
        roads.add(runMs);
    }

    /** Fixed words only. */
    public synchronized void event(String what) {
        if (events.size() < MAX_EVENTS) events.add(what);
    }

    /** The numbers since the last call, as one line of JSON, and begins again. */
    synchronized String line(long wall, long now, Usage u) {
        long took = Math.max(1, now - sinceMs);
        StringBuilder b = new StringBuilder(700);
        b.append("{\"t\":").append(wall).append(",\"up\":").append(now / 1000).append(",\"ms\":").append(took);
        text(b.append(",\"source\":"), kind);
        if (hiddenMs >= 0) b.append(",\"age_hidden_max\":").append(hiddenMs);
        b.append(",\"views\":{");
        boolean first = true;
        for (Map.Entry<String, View> e : views.entrySet()) {
            if (!first) b.append(',');
            first = false;
            View v = e.getValue();
            text(b, e.getKey());
            b.append(":{\"pictures_s\":").append(perSecond(v.pictures, took));
            v.age.write(b, "age_ms");
            b.append(",\"looks_s\":").append(perSecond(v.looks, took));
            v.answer.write(b, "answer_ms");
            b.append('}');
        }
        text(b.append("},\"detector\":{\"way\":"), way);
        runs.write(b, "run_ms");
        b.append('}');
        roads.write(b, "road_ms");
        // 100 is one whole core; the player has eight.
        b.append(",\"cpu\":").append(Math.max(0, u.cpuMs - cpuMs) * 100 / took);
        b.append(",\"java_kb\":").append(u.javaKb).append(",\"native_kb\":").append(u.nativeKb);
        b.append(",\"threads\":").append(u.threads).append(",\"events\":[");
        for (int i = 0; i < events.size(); i++) text(b.append(i == 0 ? "" : ","), events.get(i));
        b.append("]}");
        events.clear();
        clear();
        sinceMs = now;
        cpuMs = u.cpuMs;
        return b.toString();
    }

    /** With one digit, always with a point. */
    private static String perSecond(int count, long ms) {
        long tenths = Math.round(count * 10_000.0 / ms);
        return tenths / 10 + "." + tenths % 10;
    }

    private static void text(StringBuilder b, String s) {
        b.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else b.append(c < ' ' ? ' ' : c);
        }
        b.append('"');
    }
}
