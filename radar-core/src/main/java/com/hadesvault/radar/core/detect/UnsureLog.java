/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import java.util.Arrays;
import java.util.Locale;
import java.util.TimeZone;
import java.util.function.Consumer;

/**
 * Notes the moments that help most with the training: a thing that kept its plain word, one that lost or changed its exact
 * name, or one that vanished near the car. One short line for each, without any picture or place; the step moments in training/
 * finds the picture in the videos of the player's recorder. Only for people who draw: nothing in the app reads it, and it is
 * off unless the app around Radar switches it on. One thread; takes memory only for a line.
 */
public final class UnsureLog {
    /** From here on a vanished thing counts, as Thresholds.MEDIUM. */
    private static final float NEAR = 0.3f;
    /** Smaller things cannot be recognised by a person either. */
    private static final float SMALLEST = 0.06f;
    /** A thing says its name after some looks. */
    private static final int LOOKS = 3;
    /** What leaves at the side of the picture has not vanished. */
    private static final float EDGE = 0.04f;
    static final int MINUTE_MOST = 8;
    /** The rest is kept for people and two-wheelers that vanished: these moments are rare and matter most. */
    static final int COMMON_MOST = 5;
    private static final long MINUTE_MS = 60_000;
    /** A parked thing gets a new number now and then. At the same place it is most likely still the same. */
    private static final long SAME_PLACE_MS = 120_000;
    private static final float SAME_PLACE = 0.5f;
    /** After such a pause the view was closed or changed, so nothing has vanished. */
    private static final long PAUSE_MS = 5000;

    /** What was last known about one followed thing. */
    private static final class Known {
        int id;
        Kind word;
        /** The exact name that it had before, or null. */
        Kind before;
        int looks;
        boolean noted;
        boolean here;
        float near;
        float left, top, right, bottom;
        final int[] best = new int[Detection.BEST];
        final float[] values = new float[Detection.BEST];

        void begin(Track t) {
            id = t.id;
            word = t.kind;
            before = null;
            looks = 0;
            noted = false;
        }

        void look(Track t) {
            // From a plain word to an exact one is the normal way, and no doubt.
            if (word != t.kind && !word.plain()) before = word;
            word = t.kind;
            looks++;
            here = true;
            near = t.height() * t.kind.sizeFactor;
            left = t.left;
            top = t.top;
            right = t.right;
            bottom = t.bottom;
            System.arraycopy(t.best, 0, best, 0, best.length);
            System.arraycopy(t.bestValues, 0, values, 0, values.length);
        }

        boolean clear() {
            return bottom - top >= SMALLEST && right - left >= SMALLEST / 2;
        }

        boolean atEdge() {
            return left < EDGE || right > 1 - EDGE || bottom > 1 - EDGE;
        }
    }

    private static final class View {
        final String id;
        final Known[] known = new Known[Tracker.MAX];
        int count;
        long lookMs;

        View(String id) {
            this.id = id;
            for (int i = 0; i < known.length; i++) known[i] = new Known();
        }

        Known find(Track t) {
            for (int i = 0; i < count; i++) if (known[i].id == t.id) return known[i];
            // What has gone keeps its place until the end of the look.
            if (count == known.length) return null;
            known[count].begin(t);
            return known[count++];
        }

        void remove(int i) {
            Known gone = known[i];
            known[i] = known[--count];
            known[count] = gone;
        }
    }

    /** A line that was written. */
    private static final class Note {
        String why, view;
        Kind word;
        long at;
        float left, top, right, bottom;
    }

    private final Consumer<String> out;
    private final TimeZone zone;
    private View[] views = {};
    /** In a circle; more than that cannot come in {@link #SAME_PLACE_MS}. */
    private final Note[] notes = new Note[MINUTE_MOST * (int) (SAME_PLACE_MS / MINUTE_MS + 1)];
    private int written;

    /** @param out gets each line; it must not write to the disk on this thread */
    public UnsureLog(Consumer<String> out) {
        this(out, TimeZone.getDefault());
    }

    UnsureLog(Consumer<String> out, TimeZone zone) {
        this.out = out;
        this.zone = zone;
    }

    /**
     * After each look of the detector.
     *
     * @param view   id of the source, for example "rec:front"
     * @param things only those that are shown count
     * @param labels for the names of the classes
     * @param pictureMs clock time of the picture. With exact it is the time in the name of the video plus the time inside of it
     * @param kmh    NaN when not known
     * @param now    a clock that never jumps
     */
    public void look(String view, Tracker things, LabelMap labels, long pictureMs, boolean exact, float kmh, long now) {
        View v = view(view);
        if (now - v.lookMs > PAUSE_MS) v.count = 0;
        v.lookMs = now;
        for (int i = 0; i < v.count; i++) v.known[i].here = false;
        for (int i = 0; i < things.count; i++) {
            Track t = things.tracks[i];
            Known k = t.shown ? v.find(t) : null;
            if (k == null) continue;
            k.look(t);
            if (k.noted || k.looks < LOOKS || !k.clear()) continue;
            if (k.before != null && k.before != k.word) k.noted = note("renamed", v, k, labels, pictureMs, exact, kmh, now);
            else if (k.word.plain()) k.noted = note("plain", v, k, labels, pictureMs, exact, kmh, now);
        }
        for (int i = v.count - 1; i >= 0; i--) {
            Known k = v.known[i];
            if (k.here) continue;
            v.remove(i);
            k.before = null;
            if (k.looks >= LOOKS && k.near >= NEAR && !k.atEdge()) note("gone", v, k, labels, pictureMs, exact, kmh, now);
        }
    }

    private View view(String id) {
        for (View v : views) if (v.id.equals(id)) return v;
        views = Arrays.copyOf(views, views.length + 1);
        return views[views.length - 1] = new View(id);
    }

    /** @return true when it was written */
    private boolean note(String why, View v, Known k, LabelMap labels, long pictureMs, boolean exact, float kmh, long now) {
        int lately = 0;
        for (Note n : notes) {
            if (n == null || now - n.at > SAME_PLACE_MS) continue;
            if (now - n.at < MINUTE_MS) lately++;
            if (n.why.equals(why) && n.view.equals(v.id) && n.word == k.word && PostProcess.overlap(k.left, k.top, k.right,
                    k.bottom, n.left, n.top, n.right, n.bottom) > SAME_PLACE) return false;
        }
        if (lately >= (why.equals("gone") && k.word.vulnerable ? MINUTE_MOST : COMMON_MOST)) return false;
        int at = written++ % notes.length;
        if (notes[at] == null) notes[at] = new Note();
        Note n = notes[at];
        n.why = why;
        n.view = v.id;
        n.word = k.word;
        n.at = now;
        n.left = k.left;
        n.top = k.top;
        n.right = k.right;
        n.bottom = k.bottom;
        out.accept(line(why, v.id, k, labels, pictureMs, exact, kmh));
        return true;
    }

    private String line(String why, String view, Known k, LabelMap labels, long pictureMs, boolean exact, float kmh) {
        StringBuilder text = new StringBuilder(260);
        text.append("{\"t\":").append(pictureMs).append(",\"zone\":").append(zone.getOffset(pictureMs) / 60_000);
        text.append(",\"exact\":").append(exact).append(",\"view\":\"").append(plainText(view));
        text.append("\",\"why\":\"").append(why).append("\",\"word\":\"").append(name(k.word)).append('"');
        if (k.before != null) text.append(",\"was\":\"").append(name(k.before)).append('"');
        text.append(",\"best\":[");
        for (int i = 0; i < k.best.length && k.best[i] >= 0; i++) {
            text.append(i == 0 ? "[\"" : ",[\"").append(plainText(labels.name(k.best[i]))).append("\",");
            text.append(share(k.values[i])).append(']');
        }
        text.append("],\"box\":[").append(share(k.left)).append(',').append(share(k.top)).append(',').append(share(k.right));
        text.append(',').append(share(k.bottom)).append("],\"speed\":\"").append(band(kmh)).append("\"}");
        return text.toString();
    }

    /** Only a band: the exact speed is nobody's business. The same words as in training/. */
    static String band(float kmh) {
        if (Float.isNaN(kmh)) return "unknown";
        return kmh < 5 ? "0-5" : kmh < 15 ? "5-15" : kmh < 40 ? "15-40" : "over_40";
    }

    private static String share(float v) {
        return String.format(Locale.ROOT, "%.3f", Float.isNaN(v) ? 0 : PostProcess.clamp(v));
    }

    /** As in the class list of training/. */
    private static String name(Kind k) {
        return k.label.replace(' ', '_');
    }

    /** Names of classes and views are fixed words; anything else in them would break the line. */
    private static String plainText(String s) {
        return s.replaceAll("[^A-Za-z0-9_: -]", "");
    }
}
