/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;

/**
 * The figures as pictures: each is made once for its scale and theme, on another thread, and then only copied. Until its picture is
 * there, which takes a few hundredths of a second, a figure is its plain form in one colour, so an alert never waits.
 * All but the making belongs to the thread that draws, and {@link #draw} needs no new memory. No Android classes.
 */
final class Figures {
    interface Maker {
        /** @param drawing draws with one unit for a pixel. Null or an OutOfMemoryError when there is no memory for it */
        Picture make(int width, int height, Drawing drawing);
    }

    interface Drawing {
        void draw(Pen p);
    }

    /** Pictures for one scale and theme. */
    private static final class Set {
        final Coat coat;
        final float metre;
        final Made[] all = new Made[Figure.values().length * (LOOKS.length + TRAILS) * TURNS];

        Set(Coat coat, float metre) {
            this.coat = coat;
            this.metre = metre;
        }
    }

    private static final class Made {
        final Set set;
        final int at;
        /** Null while it is made, and when there was no memory for it. */
        volatile Picture picture;
        float left, top;
        /** Its memory is in the sum. */
        boolean counted;
        long used;

        Made(Set set, int at) {
            this.set = set;
            this.at = at;
        }
    }

    /** More than one scale on the home screen needs; the full screen needs 2 MB. */
    static final int MOST_BYTES = 4 << 20;
    private static final int TURNS = 4;
    private static final Figure.Look[] LOOKS = Figure.Look.values();
    /** Jam, road and reversing: then nothing is made again when the scale changes. */
    private static final int SETS = 3;
    /** Of the trail behind what moves: seconds of its way and at most so many metres. It gets longer in four steps. */
    static final float TRAIL_SECONDS = 0.5f, TRAIL_MOST = 2;
    /** Trails have three colours: without an alert, amber and red. */
    private static final int TRAILS = 3;

    private final Maker maker;
    private final Executor worker;
    private final Runnable ready;
    /** The first one is in use. */
    private final Set[] sets = new Set[SETS];
    private final Queue<Made> finished = new ConcurrentLinkedQueue<>();
    private final Shortage shortage;
    /** There is no memory, so none is made. The worker reads it too. */
    private volatile boolean paused;
    private long frame;
    private int bytes;

    /**
     * @param worker makes the pictures one after the other
     * @param ready  called on the worker when a picture is there: ask for a new frame
     */
    Figures(Maker maker, Executor worker, Runnable ready) {
        this(maker, worker, ready, new Shortage());
    }

    /** @param shortage shared with the other pictures of the same surface */
    Figures(Maker maker, Executor worker, Runnable ready, Shortage shortage) {
        this.shortage = shortage;
        this.maker = maker;
        this.worker = worker;
        this.ready = ready;
    }

    /**
     * Before {@link #begin}, and again when memory was missing for something else. Without it a figure for which there was no memory
     * stays plain.
     *
     * @return true when memory was missing: all figures are forgotten, and the caller frees its own pictures
     */
    boolean time(long now) {
        boolean begins = shortage.begins(now);
        paused = shortage.lasts(now);
        if (begins) rest();
        return begins;
    }

    /** Before the figures of a frame. @param metre pixels of one metre */
    void begin(Coat coat, float metre) {
        frame++;
        use(coat, metre);
        for (Made m = finished.poll(); m != null; m = finished.poll()) {
            // Its scale can be forgotten by now.
            for (Set s : sets) {
                if (s != m.set) continue;
                m.counted = true;
                bytes += m.picture.bytes();
            }
        }
        while (bytes > MOST_BYTES && forgetOldest()) continue;
    }

    private void use(Coat coat, float metre) {
        int at = 0;
        while (at < SETS - 1 && sets[at] != null && (sets[at].coat != coat || sets[at].metre != metre)) at++;
        Set s = sets[at];
        if (s == null || s.coat != coat || s.metre != metre) {
            if (s != null) for (Made m : s.all) if (m != null && m.counted) bytes -= m.picture.bytes();
            s = new Set(coat, metre);
        }
        for (; at > 0; at--) sets[at] = sets[at - 1];
        sets[0] = s;
    }

    /** What was not in the last frames. */
    private boolean forgetOldest() {
        Made oldest = null;
        for (Set s : sets) {
            if (s == null) continue;
            for (Made m : s.all) {
                if (m != null && m.counted && m.used < frame - 1 && (oldest == null || m.used < oldest.used)) oldest = m;
            }
        }
        if (oldest == null) return false;
        oldest.set.all[oldest.at] = null;
        bytes -= oldest.picture.bytes();
        return true;
    }

    /** Has it made before it is needed. After {@link #begin}. */
    void prepare(Figure f, Figure.Look look, int turn) {
        made(f, look, f.upright() ? 0 : turn);
    }

    /**
     * Draws a figure with its middle, or the place on which it stands, at x, y; one unit of the pen is a pixel.
     *
     * @param turn     0, 90, 180 or 270 degrees; without a meaning for who stands upright
     * @param tone     1 as bright as usual, 0 like the ground
     * @param strength 1 for what is seen at its place, 0.6 where the place is not sure, less for what is only expected
     */
    void draw(Pen p, Figure f, float x, float y, int turn, Figure.Look look, float tone, float strength) {
        // An alert is never pale.
        if (look.alert()) tone = 1;
        Made m = made(f, look, f.upright() ? 0 : turn);
        Picture picture = m == null ? null : m.picture;
        if (picture != null) {
            // Whole pixels, or its fine lines get lost.
            p.picture(picture, Math.round(x) + m.left, Math.round(y) + m.top, tone, sets[0].coat.ground, strength);
            return;
        }
        float scale = f.scale(sets[0].metre, look);
        p.push(x, y, scale, f.upright() ? 0 : turn);
        f.plain(p, sets[0].coat, look, tone, strength, scale);
        p.pop();
    }

    /** @return null while there is no memory */
    private Made made(Figure f, Figure.Look look, int turn) {
        int quarter = turn / 90 & 3;
        int at = (f.ordinal() * (LOOKS.length + TRAILS) + look.ordinal()) * TURNS + quarter;
        Made m = sets[0].all[at];
        if (m == null) {
            if (paused) return null;
            Made n = m = add(at);
            float metre = sets[0].metre;
            Coat coat = sets[0].coat;
            worker.execute(() -> make(n, f.room(metre, quarter * 90, look), p -> f.paint(p, coat, metre, quarter * 90, look)));
        }
        m.used = frame;
        return m;
    }

    private Made add(int at) {
        return sets[0].all[at] = new Made(sets[0], at);
    }

    /** On the worker. @param drawing has its middle at 0, 0 */
    private void make(Made m, float[] room, Drawing drawing) {
        // Ordered before the memory was missing, and forgotten since.
        if (paused) return;
        int left = (int) Math.floor(room[0]);
        int top = (int) Math.floor(room[1]);
        Picture made = shortage.make(() -> maker.make((int) Math.ceil(room[2]) - left, (int) Math.ceil(room[3]) - top, p -> {
            p.push(-left, -top, 1, 0);
            drawing.draw(p);
            p.pop();
        }));
        // Without memory it stays the plain form until the next try, see time().
        if (made == null) return;
        m.left = left;
        m.top = top;
        // Last, because the other thread reads the rest after it.
        m.picture = made;
        finished.add(m);
        ready.run();
    }

    /** The memory that all pictures take, up to the last {@link #begin}. */
    int bytes() {
        return bytes;
    }

    /** Forgets all of them, while something else is shown. */
    void rest() {
        for (int i = 0; i < SETS; i++) sets[i] = null;
        finished.clear();
        bytes = 0;
    }

    // --- Below the figures

    /** The ground on which something can be whose place is not sure. @param rx half its width in pixels */
    static void patch(Pen p, Coat coat, float x, float y, float rx, float ry, float strength) {
        // Several of them, so that it has no hard edge.
        for (int i = 0; i < 5; i++) p.oval(x, y, rx * (1 - 0.035f * i), ry * (1 - 0.035f * i), Coat.part(coat.light, 0.022f * strength), 0);
    }

    /**
     * Where something came from. Only for what is proved to move, and not for persons. Nothing until its picture is ready.
     *
     * @param speed in metres a second
     */
    void trail(Pen p, Figure f, float x, float y, int turn, Figure.Look look, float speed) {
        int step = Math.round(Math.min(TRAIL_MOST, speed * TRAIL_SECONDS) / TRAIL_MOST * TURNS) - 1;
        if (step < 0) return;
        int color = look == Figure.Look.DANGER ? 2 : look == Figure.Look.WARNING ? 1 : 0;
        int at = (f.ordinal() * (LOOKS.length + TRAILS) + LOOKS.length + color) * TURNS + step;
        Made m = sets[0].all[at];
        if (m == null) {
            if (paused) return;
            Made n = m = add(at);
            float metre = sets[0].metre;
            int light = look.alert() ? look.color : sets[0].coat.light;
            // Behind a narrow one a wide trail would look like a beam of light.
            float strength = look.alert() ? 0.55f : f.narrow() ? 0.24f : 0.34f;
            float scale = f.scale(metre, look);
            float half = f.outline.bounds()[2] * (f.narrow() ? 0.5f : 0.84f) * metre / Figure.METRE;
            float from = f.outline.bounds()[3] * 0.6f * scale;
            float to = from + (step + 1) * TRAIL_MOST / TURNS * metre;
            worker.execute(() -> make(n, new float[]{-half - 1, from - 1, half + 1, to + 1}, q -> q.area(
                    new float[]{-half, from, half, from, half * 0.45f, to, -half * 0.45f, to},
                    Fade.line(0, from, 0, to, new int[]{light & 0xFFFFFF, Coat.part(light, strength), light & 0xFFFFFF}, 0, 0.15f, 1), 0)));
        }
        m.used = frame;
        if (m.picture == null) return;
        p.push(Math.round(x), Math.round(y), 1, turn);
        p.picture(m.picture, m.left, m.top, 1, sets[0].coat.ground, 1);
        p.pop();
    }
}
