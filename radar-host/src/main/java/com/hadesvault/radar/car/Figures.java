/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;

/**
 * Keeps all parts of the drawing as pictures, because a canvas copies faster than it draws. Small parts, which are few, are made when
 * they are needed first. Vehicles look different at each place, so there is one picture for each step of a metre aside and two along,
 * and it is pulled exactly to the place and size of its vehicle. They are made on another thread: until the one of a step is ready the
 * nearest ready one is pulled a little farther, and without any the vehicle is a plain form, so an alert never waits. While there is no
 * memory for pictures the small parts are drawn without them.
 * All but the making belongs to the thread that draws, and a drawing needs no new memory. No Android classes.
 */
final class Figures {
    interface Maker {
        /** @param drawing draws with one unit for a pixel. Null or an OutOfMemoryError when there is no memory for it */
        Picture make(int width, int height, Drawing drawing);
    }

    interface Drawing {
        void draw(Pen p);
    }

    /** How a vehicle is known. */
    static final int SEEN = 0, EXPECTED = 1, LOST = 2;

    /** One kept picture. */
    static final class Made {
        final long key;
        private final int set;
        /** Null while it is made, and when there was no memory for it. */
        volatile Picture picture;
        /** Its corner, and pixels of it for one of the surface. */
        float left, top, sharp = 1;
        /** Of a vehicle: the pixels of both rear feet and of the middle of its far edge. */
        private final float[] feet = new float[6];
        private boolean counted;
        private long used;
        /** Of a small part without a picture: how it is drawn. */
        private Drawing plain;

        private Made(long key, int set) {
            this.key = key;
            this.set = set;
        }
    }

    /** With the ground of the whole screen all pictures of one surface need less than 12 MB. */
    static final int MOST_BYTES = 7 << 20;
    private static final int MOST = 240;
    /** Keys of vehicles are above this one, those of other parts below it. */
    private static final long VEHICLE = 1L << 40;
    /** Of a key: the steps of the place are its last bits, the looks of the vehicle the others. */
    private static final int PLACE_BITS = 16, STEPS = 128;
    /** The last of those looks: open ends, shade and length. With others of them it is still the same kind of vehicle. */
    private static final int LENGTH_BITS = 4, FINE_BITS = 8;
    /** So far away another step may stand for one that is not ready, in steps. */
    private static final int FAR_STEPS = 5;
    /** One that is made before it is needed is good enough for so many steps around. */
    private static final int PREPARED_STEPS = 2;
    /** A two-wheeler is a little too big, so that nobody overlooks it, and never narrower than so many pixels. */
    private static final float BIGGER = 1.28f, LEAST_WIDE = 24;
    /** Room around a vehicle for its lines. */
    private static final float ROOM = 10;
    /** Kept a little bigger than shown, they stay crisp when they are pulled. Not on a big surface, for its memory. */
    private static final float SHARP = 1.25f;
    private static final int BIG_SURFACE = 600_000;
    private static final float DASH = 8;
    /** Half the side of a picture for {@link #lay}. */
    static final int LAID = 48;

    private final Maker maker;
    private final Executor worker;
    private final Runnable ready;
    private final Made[] all = new Made[MOST];
    private int count;
    private final Queue<Made> finished = new ConcurrentLinkedQueue<>();
    private final Shortage shortage;
    /** There is no memory, so none is made. The worker reads it too. */
    private volatile boolean paused;
    /** Counts how often all were forgotten: what was ordered before does not matter any more. */
    private volatile int set;
    private long frame;
    private int bytes;
    private Palette look;
    private Stage stage;
    private float sharp;
    private final float[] to = new float[6];
    private final float[] pull = new float[6];
    private final float[] corners = new float[8];

    /**
     * @param worker makes the pictures of vehicles one after the other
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
     * Before {@link #begin}, and again when memory was missing for something else.
     *
     * @return true when memory was missing: all pictures are forgotten, and the caller frees its own ones
     */
    boolean time(long now) {
        boolean begins = shortage.begins(now);
        paused = shortage.lasts(now);
        if (begins) rest();
        return begins;
    }

    /** Before a frame. */
    void begin(Palette look, Stage stage) {
        frame++;
        if (look != this.look || stage != this.stage) {
            rest();
            this.look = look;
            this.stage = stage;
            sharp = stage.width * stage.height > BIG_SURFACE ? 1 : SHARP;
        }
        for (Made m = finished.poll(); m != null; m = finished.poll()) if (m.set == set) count(m);
        while (bytes > MOST_BYTES && forgetOldest()) continue;
    }

    private void count(Made m) {
        m.counted = true;
        bytes += m.picture.bytes();
    }

    /** What was not in the last frames. */
    private boolean forgetOldest() {
        int oldest = -1;
        for (int i = 0; i < count; i++) {
            Made m = all[i];
            if (m.picture != null && m.counted && m.used < frame - 1 && (oldest < 0 || m.used < all[oldest].used)) oldest = i;
        }
        if (oldest < 0) return false;
        bytes -= all[oldest].picture.bytes();
        all[oldest] = all[--count];
        all[count] = null;
        return true;
    }

    /** The memory that all pictures take, up to the last {@link #begin}. */
    int bytes() {
        return bytes;
    }

    /** Forgets all of them, while something else is shown. */
    void rest() {
        set++;
        for (int i = 0; i < count; i++) all[i] = null;
        count = 0;
        finished.clear();
        bytes = 0;
        stage = null;
    }

    // --- Small parts

    /** @return the picture with this number, null when {@link #make} has to make it first */
    Made find(int part) {
        Made m = of(part);
        if (m != null) m.used = frame;
        return m;
    }

    private Made of(long key) {
        for (int i = 0; i < count; i++) if (all[i].key == key) return all[i];
        return null;
    }

    private Made add(long key) {
        if (count == MOST && !forgetOldest()) return null;
        Made m = new Made(key, set);
        m.used = frame;
        return all[count++] = m;
    }

    /** Makes it at once. @return one without a picture when there is no memory: it is not kept, so it is made when there is some again */
    Made make(int part, float left, float top, float right, float bottom, Drawing drawing) {
        Made m = new Made(part, set);
        m.used = frame;
        if (!paused) draw(m, left, top, right, bottom, 1, drawing);
        if (m.picture == null) {
            // No try for each of the other parts of this frame. The next one asks the shortage again.
            paused = true;
            m.plain = drawing;
        } else if (count < MOST || forgetOldest()) {
            all[count++] = m;
            count(m);
        }
        return m;
    }

    private void draw(Made m, float left, float top, float right, float bottom, float sharp, Drawing drawing) {
        int l = (int) Math.floor(left);
        int t = (int) Math.floor(top);
        int w = Math.max(1, (int) Math.ceil((right - l) * sharp));
        int h = Math.max(1, (int) Math.ceil((bottom - t) * sharp));
        Picture made = shortage.make(() -> maker.make(w, h, p -> {
            p.push(-l * sharp, -t * sharp, sharp, 0);
            drawing.draw(p);
            p.pop();
        }));
        if (made == null) return;
        m.left = l;
        m.top = t;
        m.sharp = sharp;
        // Last, because the other thread reads the rest after it.
        m.picture = made;
    }

    /** Where it was made, as it is. */
    void put(Pen p, Made m, float strength) {
        if (strength <= 0.004f) return;
        if (m.picture == null) plain(p, m, 0, 0, 1, strength);
        else p.picture(m.picture, m.left, m.top, 1, 0, strength);
    }

    /** With its 0, 0 at this place, and bigger or smaller. */
    void put(Pen p, Made m, float x, float y, float scale, float tone, float strength) {
        if (strength <= 0.004f) return;
        if (m.picture == null) {
            plain(p, m, x, y, scale, strength);
            return;
        }
        pull[0] = pull[3] = scale;
        pull[1] = pull[2] = 0;
        pull[4] = x + m.left * scale;
        pull[5] = y + m.top * scale;
        p.pulled(m.picture, pull, tone, look.road, strength);
    }

    /** Slow, but a person or the words of an alert must not vanish because memory is missing. */
    private static void plain(Pen p, Made m, float x, float y, float scale, float strength) {
        p.push(x, y, scale, 0);
        m.plain.draw(strength < 1 ? new Faint(p, strength) : p);
        p.pop();
    }

    /** Lays it on the road: its middle there, and its edges so many metres aside and ahead. Only soft grounds, so nothing without a picture. */
    void lay(Pen p, Made m, float x, float y, float halfX, float halfY, float strength) {
        if (m.picture == null || strength <= 0.004f) return;
        Eye e = stage.eye;
        float top = e.y(y + halfY, 0);
        float bottom = e.y(y - halfY, 0);
        float wide = halfX * e.metre(y);
        float lean = (e.x(x, y - halfY, 0) - e.x(x, y + halfY, 0)) / 2;
        // The picture goes from -LAID to LAID in both ways.
        pull[0] = wide / LAID;
        pull[1] = 0;
        pull[2] = lean / LAID;
        pull[3] = (bottom - top) / 2 / LAID;
        pull[4] = e.x(x, y + halfY, 0) - wide;
        pull[5] = top;
        p.pulled(m.picture, pull, 1, look.road, strength);
    }

    // --- Vehicles

    /** How much bigger a two-wheeler is drawn than it is. */
    static float bigger(Stage s, Form f, float y, float wide) {
        return f == Form.TWO ? Math.max(BIGGER, LEAST_WIDE * s.size / (s.eye.metre(y) * wide)) : 1;
    }

    private static long key(Form f, float x, float y, float along, int turn, int level, int how, boolean openFront, boolean openRear, float far) {
        long k = f.ordinal();
        k = k << 2 | how;
        k = k << 2 | level;
        k = k << 2 | (turn / 90 & 3);
        k = k << 2 | (openFront ? 2 : 0) | (openRear ? 1 : 0);
        k = k << 2 | (level > 0 || how != SEEN ? 0 : Math.round(far * 3));
        // Buses, lorries and trains.
        k = k << 4 | (f == Form.LONG ? Math.max(0, Math.min(15, Math.round((along - 5) / 3))) : 0);
        k = VEHICLE | k << PLACE_BITS;
        return k | step(Math.round(x)) << 8 | step(Math.round(y / 2));
    }

    private static int step(int v) {
        return Math.max(0, Math.min(255, v + STEPS));
    }

    /** Nearby things are bright, far ones a little quieter. 0 to 1. */
    static float far(float x, float y, float wide, float along) {
        float dx = Math.max(0, Math.abs(x) - wide / 2 - 0.9f);
        float dy = Math.max(0, Math.abs(y) - along / 2 - Stage.CAR_LONG);
        return Math.max(0, Math.min(1, ((float) Math.hypot(dx, dy) - 1.5f) / 8));
    }

    /** Has it made before it is needed, unless there is one close by. */
    void prepare(Form f, float x, float y, float wide, float along, int turn, int level, int how, boolean openFront, boolean openRear) {
        long key = key(f, x, y, along, turn, level, how, openFront, openRear, far(x, y, wide, along));
        for (int i = 0; i < count; i++) {
            if (all[i].key >> PLACE_BITS != key >> PLACE_BITS || steps(all[i].key, key) > PREPARED_STEPS) continue;
            all[i].used = frame;
            return;
        }
        made(key, f, wide, along);
    }

    private static int length(long key) {
        return (int) (key >> PLACE_BITS) & (1 << LENGTH_BITS) - 1;
    }

    private static int steps(long a, long b) {
        return Math.abs((int) (a >> 8 & 255) - (int) (b >> 8 & 255)) + Math.abs((int) (a & 255) - (int) (b & 255));
    }

    /**
     * Draws it at this place on the road, in metres, as big as it is.
     *
     * @param tone     1 as it is, 0 like the road
     * @param strength 1 as it is, 0 not to be seen
     */
    void vehicle(Pen p, Form f, float x, float y, float wide, float along, int turn, int level, int how, boolean openFront, boolean openRear,
            float tone, float strength) {
        if (strength <= 0.004f) return;
        long key = key(f, x, y, along, turn, level, how, openFront, openRear, far(x, y, wide, along));
        Made m = made(key, f, wide, along);
        if (m == null || m.picture == null) m = nearest(key);
        float more = bigger(stage, f, y, wide);
        float w = wide * more;
        float l = along * Math.min(more, BIGGER);
        boolean across = turn == 90 || turn == 270;
        float halfX = (across ? l : w) / 2;
        float halfY = (across ? w : l) / 2;
        float high = how == EXPECTED ? 0 : f.high;
        if (m == null) {
            plain(p, f, x, y, halfX, halfY, level, how, tone, strength);
            return;
        }
        m.used = frame;
        feet(stage.eye, x, y, halfX, halfY, high, to);
        float[] a = m.feet;
        // The one picture of a plane that puts these three points where they belong.
        float ux = a[2] - a[0];
        float uy = a[3] - a[1];
        float vx = a[4] - a[0];
        float vy = a[5] - a[1];
        float d = (ux * vy - vx * uy) * m.sharp;
        float tx = to[2] - to[0];
        float ty = to[3] - to[1];
        float sx = to[4] - to[0];
        float sy = to[5] - to[1];
        pull[0] = (tx * vy - sx * uy) / d;
        pull[1] = (ty * vy - sy * uy) / d;
        pull[2] = (sx * ux - tx * vx) / d;
        pull[3] = (sy * ux - ty * vx) / d;
        float left = (m.left - a[0]) * m.sharp;
        float top = (m.top - a[1]) * m.sharp;
        pull[4] = to[0] + pull[0] * left + pull[2] * top;
        pull[5] = to[1] + pull[1] * left + pull[3] * top;
        p.pulled(m.picture, pull, tone, look.road, strength);
    }

    private static void feet(Eye e, float x, float y, float halfX, float halfY, float high, float[] to) {
        to[0] = e.x(x - halfX, y - halfY, 0);
        to[1] = to[3] = e.y(y - halfY, 0);
        to[2] = e.x(x + halfX, y - halfY, 0);
        to[4] = e.x(x, y + halfY, high);
        to[5] = e.y(y + halfY, high);
    }

    /** One that looks the same, else one of another shade, length or open end: that is less to see than a plain form for a moment. */
    private Made nearest(long key) {
        Made best = null;
        int least = Integer.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            Made m = all[i];
            if (m.picture == null || m.key >> PLACE_BITS + FINE_BITS != key >> PLACE_BITS + FINE_BITS) continue;
            int far = steps(m.key, key);
            if (far > FAR_STEPS) continue;
            if (m.key >> PLACE_BITS != key >> PLACE_BITS) far += (FAR_STEPS + 1) * (1 + Math.abs(length(m.key) - length(key)));
            if (far >= least) continue;
            least = far;
            best = m;
        }
        return best;
    }

    /** @return the picture of this step, which may still be made; null while there is no memory */
    private Made made(long key, Form f, float wide, float along) {
        Made known = of(key);
        if (known != null) {
            known.used = frame;
            return known;
        }
        if (paused) return null;
        Made m = add(key);
        if (m == null) return null;
        float x = (int) (key >> 8 & 255) - STEPS;
        float y = ((int) (key & 255) - STEPS) * 2;
        long k = key >> PLACE_BITS;
        float l = f == Form.LONG ? 5 + 3 * (k & 15) : f.along;
        float far = (k >> 4 & 3) / 3f;
        boolean openFront = (k >> 7 & 1) > 0;
        boolean openRear = (k >> 6 & 1) > 0;
        int turn = (int) (k >> 8 & 3) * 90;
        int level = (int) (k >> 10 & 3);
        int how = (int) (k >> 12 & 3);
        Palette look = this.look;
        Stage s = stage;
        float sharp = this.sharp;
        worker.execute(() -> {
            // Ordered before the memory was missing, and forgotten since.
            if (paused || m.set != set) return;
            float more = bigger(s, f, y, f.wide);
            float w = f.wide * more;
            float h = l * Math.min(more, BIGGER);
            boolean across = turn == 90 || turn == 270;
            float halfX = (across ? h : w) / 2;
            float halfY = (across ? w : h) / 2;
            float high = how == EXPECTED ? 0 : f.high;
            Eye e = s.eye;
            feet(e, x, y, halfX, halfY, high, m.feet);
            // All its corners are between these; far ones are nearer to each other.
            float room = (ROOM + (f == Form.TWO ? 0.2f * e.metre(y) : 0)) * Math.max(0.6f, s.size);
            float top = e.y(y + halfY, high) - room;
            float bottom = e.y(y - halfY, 0) + room;
            float left = Math.min(e.x(x - halfX, y - halfY, high), e.x(x - halfX, y + halfY, 0)) - room;
            float right = Math.max(e.x(x + halfX, y - halfY, high), e.x(x + halfX, y + halfY, 0)) + room;
            draw(m, left, top, right, bottom, sharp, p -> {
                Bodies b = new Bodies(p, e, look, s.size);
                if (how == EXPECTED) b.expected(x, y, 2 * halfX, 2 * halfY, f == Form.TWO ? 0.75f * DASH : DASH);
                else if (how == LOST) b.lost(f, x, y, w, h, turn, f == Form.TWO ? 0.75f * DASH : DASH);
                else b.vehicle(f, x, y, w, h, turn, level, far, openFront, openRear);
            });
            // Without memory it stays the plain form until the next try, see time().
            if (m.picture == null) return;
            finished.add(m);
            ready.run();
        });
        return m;
    }

    /** Its rear and its top in one colour each, for the moment until a picture is ready. */
    private void plain(Pen p, Form f, float x, float y, float halfX, float halfY, int level, int how, float tone, float strength) {
        Eye e = stage.eye;
        int body = level == 0 ? look.bright : Palette.alert(level == 2 ? com.hadesvault.radar.core.feature.AlertLevel.DANGER
                : com.hadesvault.radar.core.feature.AlertLevel.WARNING)[1];
        body = Palette.mix(look.road, body, how == SEEN ? tone : 0.3f);
        float in = 0.86f * halfX;
        quad(e.x(x - halfX, y - halfY, 0), e.y(y - halfY, 0), e.x(x + halfX, y - halfY, 0), e.x(x + in, y + halfY, f.high), e.y(y + halfY, f.high),
                e.x(x - in, y + halfY, f.high));
        if (level > 0) p.area(corners, Palette.INK, 5 * stage.size);
        p.area(corners, Palette.part(Palette.dull(body, 0.8f), strength), 0);
        quad(e.x(x - in, y - halfY, f.high), e.y(y - halfY, f.high), e.x(x + in, y - halfY, f.high), e.x(x + in, y + halfY, f.high),
                e.y(y + halfY, f.high), e.x(x - in, y + halfY, f.high));
        p.area(corners, Palette.part(body, strength), 0);
    }

    private void quad(float l0, float y0, float r0, float r1, float y1, float l1) {
        corners[0] = l0;
        corners[1] = corners[3] = y0;
        corners[2] = r0;
        corners[4] = r1;
        corners[5] = corners[7] = y1;
        corners[6] = l1;
    }
}
