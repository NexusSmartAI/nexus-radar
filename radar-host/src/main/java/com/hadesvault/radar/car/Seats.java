/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.core.around.AroundThing;
import com.hadesvault.radar.core.around.Lane;
import com.hadesvault.radar.core.feature.AlertLevel;

/**
 * Makes a calm drawing of what {@link com.hadesvault.radar.core.around.Around} knows. Each side of the car is looked at about once a
 * second, so the places come in steps, and a thing can be lost for one look. Here each figure has a seat that outlives this.
 *
 * <p>What is shown: the own lane before and behind the car, and one lane beside it on each side, which can also be the edge of the
 * road or the first lane of the others. In each the nearest vehicle and the nearest person or two-wheeler before and behind, and
 * all that is beside the car. While the car drives backwards all that is near counts. What has an alert is always shown.
 *
 * <p>How it moves: between two looks it goes on with its own speed, and a correction is spread over about a second, so that
 * nothing jumps. With an alert it is corrected much faster. This is for the eyes only: no alert ever comes from here.
 * No Android classes, and no new memory after the start.
 */
final class Seats {
    static final int MOST = 24;
    /** Middle of a thing in the next lane, in metres beside the own way: to come in, and to stay. */
    private static final float NEXT_IN = 4.9f, NEXT_STAYS = 5.5f;
    /** So far before and behind, in the own lane and in the others; and around the car that drives backwards. */
    private static final float OWN_FAR = 22, NEXT_FAR = 13, BACK_FAR = 9, STAYS_MORE = 2;
    /** Another thing takes the place of the nearest one only when it is so much nearer. */
    private static final float NEARER = 1.5f;
    /** Beside the car up to here, in metres before and behind its middle. */
    private static final float BESIDE = 3.2f;
    /** A seat waits so long for a thing that nobody sees any more, and it comes back at most so far from where it was expected. */
    private static final long WAITS_MS = 1300;
    private static final float BACK_ASIDE = 2.2f, BACK_ALONG = 6;
    /** So slowly it comes and goes. */
    private static final float COMES_MS = 250, GOES_MS = 600;
    /** How fast a correction is made, per second: usually, for what stands, and with an alert. And never faster, in metres a second. */
    private static final float PULL = 2.2f, PULL_CALM = 1.8f, PULL_ALERT = 7, FASTEST = 7;
    /** So fast a figure grows or gets shorter, in metres a second; its width a fifth of that. */
    private static final float GROWS = 7;
    /** Its speed is smoothed over such a time. */
    private static final float SPEED_MS = 500;
    /** Another name, size or sign must last so long before the drawing changes. */
    private static final long HOLDS_MS = 1500;
    /** So long it must be known before it comes, persons and two-wheelers less, and another one be nearer before it goes. */
    private static final long SURE_MS = 600, SURE_SOON_MS = 300, LOSES_MS = 700;
    /** One that found no room comes back after so long at the earliest. */
    private static final long CROWDED_MS = 2000;
    /** Until then nobody has to know that a thing is only expected: the next look comes. */
    private static final int EXPECTED_MS = 1900;
    /** Before and behind in three lanes, each for both groups. */
    private static final int ZONES = 12;

    /** One figure. */
    private static final class Seat {
        /** As it is drawn. */
        final AroundThing out = new AroundThing();
        int id;
        /** Number of its record in Around. */
        int body;
        boolean present, wanted;
        long bodyMs;
        float x, y, vx, vy;
        /** The size that it gets. */
        float wide, along;
        /** Speed of the correction. */
        float cx, cy;
        /** How much of it is there. */
        float part;
        AlertLevel level = AlertLevel.NONE;
        long otherMs;
        long beganMs, losesMs, crowdedMs;
        boolean differs;
        AroundThing from;
    }

    private static final long NEVER = Long.MIN_VALUE / 2;

    private final Seat[] seats = new Seat[MOST];
    private int count;
    private int nextId = 1;
    private long lastMs;
    private boolean began;
    private final int[] best = new int[ZONES];
    /** One of them still moves. */
    boolean moving;

    Seats() {
        for (int i = 0; i < MOST; i++) seats[i] = new Seat();
    }

    void clear() {
        count = 0;
        began = false;
    }

    int count() {
        return count;
    }

    AroundThing thing(int i) {
        return seats[i].out;
    }

    AlertLevel level(int i) {
        return seats[i].level;
    }

    /** 0 to 1: how much of it is there already, or still. */
    float part(int i) {
        return seats[i].part;
    }

    /**
     * @param found  what is known now, with the level of each
     * @param back   the car drives backwards
     */
    void update(AroundThing[] found, AlertLevel[] levels, int n, boolean back, long now) {
        // After a break nothing is carried on.
        if (began && (now < lastMs || now - lastMs > 2000)) clear();
        float dt = began && count > 0 ? (now - lastMs) / 1000f : 0;
        boolean first = !began;
        began = true;
        lastMs = now;
        for (int i = 0; i < count; i++) {
            Seat s = seats[i];
            s.present = false;
            s.from = null;
        }
        for (int i = 0; i < n; i++) {
            Seat s = of(found[i].id);
            if (s != null) take(s, found[i], levels[i], now);
        }
        for (int i = 0; i < n; i++) {
            AroundThing t = found[i];
            if (of(t.id) != null) continue;
            Seat s = waiting(t);
            if (s == null) {
                // Seen once and far away it can be nothing.
                if (!t.confirmed && levels[i] == AlertLevel.NONE || !near(t, back, 0) && levels[i] == AlertLevel.NONE) continue;
                s = free(levels[i]);
                if (s == null) continue;
                begin(s, t, first, now);
            }
            s.body = t.id;
            take(s, t, levels[i], now);
        }
        // The alert ends with its mark, whatever is still drawn.
        for (int i = 0; i < count; i++) if (!seats[i].present) seats[i].level = AlertLevel.NONE;
        choose(back, now);
        moving = false;
        for (int i = count - 1; i >= 0; i--) {
            Seat s = seats[i];
            move(s, dt);
            boolean there = s.wanted && (s.present || now - s.bodyMs <= WAITS_MS) && now - s.crowdedMs >= CROWDED_MS
                    && now - s.beganMs >= (s.out.kind.vulnerable ? SURE_SOON_MS : SURE_MS);
            if (there) s.part = Math.min(1, s.part + dt * 1000 / COMES_MS);
            else s.part -= dt * 1000 / GOES_MS;
            if (s.level != AlertLevel.NONE) s.part = 1;
            if (s.part <= 0 && !there && !(s.present && s.wanted)) {
                seats[i] = seats[--count];
                seats[count] = s;
                continue;
            }
            s.part = Math.max(0, s.part);
            if (!there && s.wanted) moving = true;
            moving |= s.out.along != s.along || s.out.wide != s.wide;
            moving |= s.part < 1 || !s.present || Math.abs(s.vx) + Math.abs(s.vy) + Math.abs(s.cx) + Math.abs(s.cy) > 0.03f;
        }
    }

    /** Nothing was free where it should be drawn. It goes, and does not come back at once. */
    void crowded(int id, long now) {
        for (int i = 0; i < count; i++) {
            Seat s = seats[i];
            if (s.id == id && now - s.crowdedMs >= CROWDED_MS) s.crowdedMs = now;
        }
    }

    private Seat of(int body) {
        for (int i = 0; i < count; i++) if (seats[i].body == body) return seats[i];
        return null;
    }

    /** The seat of a thing that was lost a moment ago and is most likely this one. */
    private Seat waiting(AroundThing t) {
        Seat nearest = null;
        float least = 1;
        for (int i = 0; i < count; i++) {
            Seat s = seats[i];
            if (s.present || s.out.kind.vulnerable != t.kind.vulnerable) continue;
            float far = Math.abs(s.x - t.aside) / BACK_ASIDE + Math.abs(s.y - t.y) / BACK_ALONG;
            if (far >= least) continue;
            least = far;
            nearest = s;
        }
        return nearest;
    }

    private Seat free(AlertLevel level) {
        if (count < MOST) return seats[count++];
        if (level == AlertLevel.NONE) return null;
        Seat worst = null;
        for (Seat s : seats) if (s.level == AlertLevel.NONE && (worst == null || Math.abs(s.y) > Math.abs(worst.y))) worst = s;
        return worst;
    }

    private void begin(Seat s, AroundThing t, boolean first, long now) {
        s.id = nextId++;
        s.x = t.aside;
        s.y = t.y;
        s.vx = t.vx;
        s.vy = t.vy;
        s.cx = s.cy = 0;
        s.part = first ? 1 : 0;
        s.differs = false;
        s.wanted = false;
        s.beganMs = first ? now - SURE_MS : now;
        s.losesMs = s.crowdedMs = NEVER;
        look(s, t);
        s.out.wide = s.wide;
        s.out.along = s.along;
    }

    private void take(Seat s, AroundThing t, AlertLevel level, long now) {
        s.present = true;
        s.from = t;
        s.bodyMs = now;
        // An alert must name what it is about.
        boolean same = s.out.kind == t.kind && s.along == t.along && s.out.exact == t.exact && s.out.across == t.across && s.out.way == t.way;
        if (same) s.differs = false;
        else if (!s.differs) {
            s.differs = true;
            s.otherMs = now;
        }
        if (s.differs && (level != AlertLevel.NONE || now - s.otherMs >= HOLDS_MS)) {
            look(s, t);
            s.differs = false;
        }
        s.level = level;
        if (level != AlertLevel.NONE) {
            // It is there at once, and does not blink when the alert ends.
            s.beganMs = now - SURE_MS;
            s.crowdedMs = NEVER;
        }
        AroundThing o = s.out;
        o.lane = t.lane;
        o.ownPossible = t.ownPossible;
        o.openFront = t.openFront;
        o.openRear = t.openRear;
        o.confirmed = t.confirmed;
        o.calm = t.calm;
        o.speed = t.speed;
        o.ageMs = t.ageMs <= EXPECTED_MS ? 0 : t.ageMs;
        o.state = t.ageMs <= EXPECTED_MS ? AroundThing.State.SEEN : t.state;
    }

    /** All that must not change all the time. */
    private static void look(Seat s, AroundThing t) {
        AroundThing o = s.out;
        o.kind = t.kind;
        s.wide = t.wide;
        s.along = t.along;
        o.exact = t.exact;
        o.errorAside = t.errorAside;
        o.errorAlong = t.errorAlong;
        o.across = t.across;
        o.heading = t.heading;
        o.way = t.way;
    }

    private static boolean near(AroundThing t, boolean back, float more) {
        float aside = Math.abs(t.aside);
        float y = Math.abs(t.y);
        if (back) return aside * aside + y * y <= (BACK_FAR + more) * (BACK_FAR + more);
        if (t.lane == Lane.OWN) return y <= OWN_FAR + more;
        // Farther away its lane is not sure, and it does not matter yet.
        return aside <= (more > 0 ? NEXT_STAYS : NEXT_IN) && y <= NEXT_FAR + more;
    }

    /** The nearest of both groups before and behind in each lane, and what is beside the car. */
    private void choose(boolean back, long now) {
        for (int i = 0; i < best.length; i++) best[i] = -1;
        for (int i = 0; i < count; i++) {
            Seat s = seats[i];
            boolean was = s.wanted;
            if (!s.present) continue;
            AroundThing t = s.from;
            s.wanted = s.level != AlertLevel.NONE || near(t, back, was ? STAYS_MORE : 0);
            if (!s.wanted || back || s.level != AlertLevel.NONE || Math.abs(t.y) < BESIDE) {
                s.losesMs = NEVER;
                continue;
            }
            int column = t.lane == Lane.OWN || t.lane == Lane.UNCLEAR && Math.abs(t.aside) < 1.85f ? 1 : t.aside < 0 ? 0 : 2;
            int at = (column * 2 + (t.y > 0 ? 0 : 1)) * 2 + (t.kind.vulnerable ? 1 : 0);
            if (best[at] >= 0) {
                Seat o = seats[best[at]];
                float mine = Math.abs(t.y) - (was ? NEARER : 0);
                float other = Math.abs(o.from.y) - (o.part > 0 ? NEARER : 0);
                if (mine >= other) {
                    loses(s, was, now);
                    continue;
                }
                loses(o, o.part > 0, now);
            }
            s.losesMs = NEVER;
            best[at] = i;
        }
    }

    /** It was nearest a moment ago, so it stays a little longer. */
    private static void loses(Seat s, boolean was, long now) {
        if (s.losesMs == NEVER) s.losesMs = now;
        s.wanted = was && now - s.losesMs < LOSES_MS;
    }

    private static void move(Seat s, float dt) {
        AroundThing o = s.out;
        if (dt > 0) {
            if (s.present) {
                float on = 1 - (float) Math.exp(-dt * 1000 / SPEED_MS);
                s.vx += (s.from.vx - s.vx) * on;
                s.vy += (s.from.vy - s.vy) * on;
                float pull = s.level.compareTo(AlertLevel.WARNING) >= 0 ? PULL_ALERT : o.calm ? PULL_CALM : PULL;
                // In small steps, because a busy player draws seldom.
                for (float left = dt; left > 0; left -= 0.02f) {
                    float d = Math.min(0.02f, left);
                    // Without an end it would be there at the same moment, however far away it is.
                    s.cx = most(s.cx + (pull * pull * (s.from.aside - s.x) - 2 * pull * s.cx) * d);
                    s.cy = most(s.cy + (pull * pull * (s.from.y - s.y) - 2 * pull * s.cy) * d);
                    s.x += (s.vx + s.cx) * d;
                    s.y += (s.vy + s.cy) * d;
                }
            } else {
                // Nobody knows more: slower and slower.
                float less = (float) Math.exp(-dt / 0.7f);
                s.x += s.vx * dt;
                s.y += s.vy * dt;
                s.vx *= less;
                s.vy *= less;
                s.cx = s.cy = 0;
            }
        }
        o.along = towards(o.along, s.along, GROWS * dt);
        o.wide = towards(o.wide, s.wide, GROWS / 5 * dt);
        o.id = s.id;
        o.x = o.aside = s.x;
        o.y = s.y;
    }

    private static float towards(float from, float to, float most) {
        return from < to ? Math.min(to, from + most) : Math.max(to, from - most);
    }

    private static float most(float v) {
        return Math.max(-FASTEST, Math.min(FASTEST, v));
    }
}
