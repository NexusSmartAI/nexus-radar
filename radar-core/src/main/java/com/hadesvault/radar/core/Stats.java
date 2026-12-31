/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import com.hadesvault.radar.core.car.Situation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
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
        /** Age of the process in seconds, so that a new one is seen; 0 when not known. */
        long processS;
    }

    /** Many times in ms; keeps the middle and the longest. */
    static final class Times {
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

        /** With the value that only 5 of 100 exceed in between. */
        void writeThree(StringBuilder b, String name) {
            if (count == 0) return;
            int[] sorted = Arrays.copyOf(all, count);
            Arrays.sort(sorted);
            b.append(",\"").append(name).append("\":[").append(sorted[count / 2]).append(',').append(sorted[count * 95 / 100]).append(',')
                    .append(worst).append(']');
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
        /** Age of the picture when the detector began with it, and the time between two answers. */
        final Times looked = new Times();
        final Times gap = new Times();
        /** Between two grey pictures with which the marks have gone on. */
        final Times grey = new Times();
        int greys;
        long unwatchedMs;
    }

    private final Map<String, View> views = new TreeMap<>();
    private final Times runs = new Times();
    private final Times roads = new Times();
    /** Around a run: from the picture to its begin, how long the detector had nothing to do, and from its end to the answer. */
    private final Times waits = new Times();
    private final Times idles = new Times();
    private final Times afters = new Times();
    /** Pictures in the decoder of the recorder's video. */
    private final Times waiting = new Times();
    /** About the recorder's video. */
    public final StatsRecorder recorder = new StatsRecorder();
    /** So long the pictures and the speed have said that the own car stands. */
    private long stillMs;
    private long gpsStillMs;
    private int stepFaults;
    private final long[] situations = new long[Situation.values().length];
    private int lost;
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
        waits.clear();
        idles.clear();
        afters.clear();
        waiting.clear();
        recorder.clear();
        stillMs = gpsStillMs = 0;
        stepFaults = 0;
        Arrays.fill(situations, 0);
        lost = 0;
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

    /** Where the time of one look went, see the listener of the engine; below 0 what is not known. */
    public synchronized void times(String view, long ageMs, long waitMs, long idleMs, long afterMs, long gapMs) {
        View v = view(view);
        if (ageMs >= 0) v.looked.add(ageMs);
        if (gapMs > 0) v.gap.add(gapMs);
        waits.add(waitMs);
        if (idleMs >= 0) idles.add(idleMs);
        afters.add(afterMs);
    }

    /** The marks of this view have gone on with a new picture, so long after the last one. */
    public synchronized void grey(String view, long gapMs) {
        View v = view(view);
        v.greys++;
        if (gapMs > 0) v.grey.add(gapMs);
    }

    /** A look had no answer that could be used. */
    public synchronized void lost() {
        lost++;
    }

    /** For so long the detection has not really watched this view. */
    public synchronized void unwatched(String view, long ms) {
        view(view).unwatchedMs += ms;
    }

    /** Who has said for so long that the own car stands. */
    public synchronized void stands(boolean pictures, boolean gps, long ms) {
        if (pictures) stillMs += ms;
        if (gps) gpsStillMs += ms;
    }

    /** A picture was lost to a fault. Counted, because it can come with each picture and would push out all other events. */
    public synchronized void stepFault() {
        stepFaults++;
    }

    public synchronized void situation(Situation now, long ms) {
        situations[now.ordinal()] += ms;
    }

    /** When a picture of the recorder is handed over: so many newer ones are still in the decoder. */
    public synchronized void decoder(int pictures) {
        waiting.add(pictures);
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
            v.looked.write(b, "look_age_ms");
            v.gap.write(b, "gap_ms");
            v.grey.write(b, "grey_gap_ms");
            if (v.greys > 0) b.append(",\"grey_s\":").append(perSecond(v.greys, took));
            if (v.unwatchedMs > 0) b.append(",\"unwatched_s\":").append((v.unwatchedMs + 500) / 1000);
            b.append('}');
        }
        text(b.append("},\"detector\":{\"way\":"), way);
        runs.write(b, "run_ms");
        waits.write(b, "wait_ms");
        idles.write(b, "idle_ms");
        afters.write(b, "after_ms");
        if (lost > 0) b.append(",\"lost\":").append(lost);
        b.append('}');
        boolean any = false;
        for (Situation s : Situation.values()) {
            long seconds = (situations[s.ordinal()] + 500) / 1000;
            if (seconds == 0) continue;
            b.append(any ? "," : ",\"situation_s\":{").append('"').append(s.name().toLowerCase(Locale.ROOT)).append("\":").append(seconds);
            any = true;
        }
        if (any) b.append('}');
        if (stillMs + gpsStillMs > 0) {
            b.append(",\"stands_s\":{\"pictures\":").append((stillMs + 500) / 1000).append(",\"gps\":").append((gpsStillMs + 500) / 1000).append('}');
        }
        if (stepFaults > 0) b.append(",\"step_faults\":").append(stepFaults);
        recorder.write(b, took);
        waiting.write(b, "decoder_waiting");
        roads.write(b, "road_ms");
        // 100 is one whole core; the player has eight.
        b.append(",\"cpu\":").append(Math.max(0, u.cpuMs - cpuMs) * 100 / took);
        b.append(",\"java_kb\":").append(u.javaKb).append(",\"native_kb\":").append(u.nativeKb);
        b.append(",\"threads\":").append(u.threads);
        if (u.processS > 0) b.append(",\"process_s\":").append(u.processS);
        b.append(",\"events\":[");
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
