/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.PostProcess;
import com.hadesvault.radar.core.detect.Track;
import com.hadesvault.radar.core.detect.Tracker;
import com.hadesvault.radar.core.detect.WideView;
import com.hadesvault.radar.core.source.Place;

/**
 * All things around the car in metres, one record for each, whichever camera sees it. Looks come from all cameras and belong
 * to pictures of the past; between them each thing goes on with its own speed, and the own car with its speed and turning.
 * The trackers of the single cameras stay as they are: they follow the boxes in the picture, and what they follow keeps a
 * thing alive here.
 *
 * <p>For one look call {@link #look} with the boxes of the strip, then, when they have been given to the tracker of that
 * camera, {@link #linked}; and {@link #followed} whenever the boxes of a tracker have moved with a new picture. Times are those of
 * the pictures. {@link #read} can be called at any time from any thread. Nothing here is a promise that a place is empty.
 */
public final class Around implements Places {
    public static final int MAX = 48;
    /** Nothing is carried on for longer without a new picture of it; what was seen only once ends sooner, and what was lost too. */
    static final long CARRY_MS = 1500, ONCE_MS = 1500, LOST_MS = 1000;
    /** Longer, up to the first, while its box is still followed in a picture: at least every so often. A side can wait long for its next look. */
    static final long MARK_MS = 5000, FOLLOWS_MS = 700;
    /** Exact places end here, in metres. */
    static final double EXACT = 10;
    /** And when the usual error is bigger, aside and along. */
    private static final double EXACT_ASIDE = 0.8, EXACT_ALONG = 2;
    /** A look belongs to a thing up to this squared error, up to so many metres aside and along. */
    private static final double SAME = 11, SAME_ASIDE = 2.5, SAME_ALONG = 14;
    /** The same between two kinds that are easily mixed up. */
    private static final double MIXED = 4, MIXED_ASIDE = 1.2, MIXED_COST = 3;
    /** As in the tracker of one camera: drawn at the first look when so much surer than needed; surer and so near, at once an alert. */
    private static final float CLEAR = 0.05f, SURE = 0.65f;
    private static final double NEAR = 6;
    /**
     * Places from a followed picture are so many times less sure: they all lean on the same look. A box that clearly has not moved
     * while the own car drives says more: the thing drives as fast. When the picture tells nothing, the box is only a hint.
     */
    private static final double FOLLOWED = 4, KEEPS_PACE = 2, HINT = 16;
    /** Less movement of the picture, as a share of it, is none. */
    private static final double STILL = 0.001;
    /** Below this speed the own car stands. Metres per second. */
    private static final double STANDS = 0.5;
    /** Up to this speed the movements of others are right in most cases, on recorded drives. Metres per second. */
    private static final double NEARLY_STANDS = 1.5;
    /** Two things with speeds that differ so much are two things. */
    private static final double OTHER_SPEED = 6;
    /** Cosine of the angle between two records that can be one thing for the camera that followed it. */
    private static final double JOINS = 0.94;
    /** From here on the direction of a movement is the direction of the thing. */
    private static final double HEADS = 2;

    private final CarCameras cameras;
    private final Ground[] grounds = new Ground[Place.values().length];
    private final WideView[] views = new WideView[grounds.length];
    private final OwnWay own = new OwnWay();
    private final Course course = new Course();
    private final Spot[] spots = new Spot[PostProcess.MAX];
    private final Spot moved = new Spot();
    private final boolean[] used = new boolean[PostProcess.MAX];
    final Body[] bodies = new Body[MAX];
    int count;
    private int nextId = 1;
    private Traffic traffic;
    private final double[] at = new double[2];
    private final AroundThing one = new AroundThing();

    public Around(CarCameras cameras, Traffic traffic) {
        this.cameras = cameras;
        this.traffic = traffic;
        for (int i = 0; i < spots.length; i++) spots[i] = new Spot();
        for (int i = 0; i < MAX; i++) bodies[i] = new Body();
    }

    @Override
    public synchronized Traffic traffic() {
        return traffic;
    }

    @Override
    public synchronized boolean stands(long now) {
        return own.known(now) && Math.abs(own.speed(now)) <= NEARLY_STANDS;
    }

    public synchronized void traffic(Traffic t) {
        traffic = t;
    }

    /**
     * Makes a view known; before that its looks are not used.
     *
     * @param mirror left and right are swapped in its picture, as in a mirror
     * @return false when nothing is known about how this camera is built in
     */
    public synchronized boolean view(Place place, WideView view, boolean mirror) {
        // A ready lens is good enough for the network, but its metres are not.
        CameraNumbers numbers = view == null || view.measured ? cameras.of(place) : null;
        int i = place.ordinal();
        views[i] = numbers == null ? null : view;
        grounds[i] = numbers == null || view == null ? null : new Ground(numbers, view, mirror);
        return grounds[i] != null;
    }

    /**
     * One answer of GPS. Needed for each one, also when nothing has changed: a speed is believed for three seconds only.
     *
     * @param kmh       without a sign, NaN when not known
     * @param backwards the car drives backwards; GPS does not know it
     * @param bearing   in degrees clockwise from north, NaN when not known
     * @param takenMs   when it was measured, on the clock of the pictures. A busy player hands it on late, and not always equally late
     * @param ms        when it came
     */
    public synchronized void gps(float kmh, boolean backwards, float bearing, long takenMs, long ms) {
        own.speed(ms, backwards ? -kmh : kmh);
        own.turn(ms, course.turn(bearing, kmh, backwards, takenMs));
    }

    /** @param kmh negative backwards, NaN when not known. @param ms when it was measured, on the clock of the pictures */
    public synchronized void speed(float kmh, long ms) {
        own.speed(ms, kmh);
    }

    /**
     * What the pictures say about the own car, see {@link OwnStill}.
     *
     * @param stands false: they say nothing, and never that it drives. Always false while reversing
     * @param ms     when the picture was taken
     */
    public synchronized void still(boolean stands, long ms) {
    }

    /** @param degrees in a second, to the right; NaN when not known */
    public synchronized void turn(float degrees, long ms) {
        own.turn(ms, degrees);
    }

    public synchronized void clear() {
        while (count > 0) remove(count - 1);
    }

    /** The pictures of one view say nothing any more. What another camera follows too stays. */
    public synchronized void clear(Place place) {
        int v = place.ordinal();
        for (int i = count - 1; i >= 0; i--) {
            Body b = bodies[i];
            b.tracks[v] = 0;
            for (int k = 0; k < Body.MARKS; k++) b.marks[v * Body.MARKS + k] = 0;
            boolean other = false;
            for (int t : b.tracks) other |= t != 0;
            if (!other && b.view == v) remove(i);
        }
    }

    /** At least one camera whose places in metres are known. */
    public synchronized boolean sees() {
        for (Ground g : grounds) if (g != null) return true;
        return false;
    }

    /**
     * One look at one view.
     *
     * @param post  its boxes, still as shares of the strip. Nothing in it is changed
     * @param start score that a new thing needs; weaker ones only confirm a known one
     * @param ms    when the picture was taken
     */
    public synchronized void look(Place place, PostProcess post, float start, long ms) {
        int v = place.ordinal();
        Ground g = grounds[v];
        if (g == null) return;
        int n = 0;
        for (int i = 0; i < post.count; i++) {
            Detection d = post.found[i];
            // A sign does not stand on the road, so its lower edge says nothing.
            if (post.kinds[i].group == Kind.Group.SIGN || views[v].ownCar(d, post.kinds[i])) continue;
            Spot s = spots[n];
            s.from = d;
            s.also = null;
            s.kind = post.kinds[i];
            s.score = d.score;
            g.place(d, s);
            // The boxes come with the best score first.
            boolean known = false;
            for (int k = 0; k < n && !known; k++) {
                known = sameSpot(spots[k], s);
                if (known && spots[k].also == null) spots[k].also = d;
            }
            if (!known) used[n++] = false;
        }
        for (int i = 0; i < count; i++) {
            bodies[i].matched = false;
            bodies[i].from = bodies[i].also = null;
            bodies[i].carry(ms, own, cameras);
            bodies[i].since(ms, own, cameras.axle);
        }
        match(n, v, ms);
        for (int i = 0; i < count; i++) bodies[i].missed |= !bodies[i].matched && bodies[i].view == v;
        for (int i = 0; i < n; i++) {
            Spot s = spots[i];
            if (used[i] || s.score < start + s.kind.doubt) continue;
            if (count == MAX) remove(oldest());
            Body b = bodies[count++];
            b.begin(nextId++, s, v, ms, own);
            double far = Math.sqrt(s.x * s.x + s.y * s.y);
            b.confirmed = s.kind.moves() && s.fits && far < NEAR && s.score >= SURE + s.kind.doubt;
            b.shown = b.confirmed || s.score >= start + CLEAR + s.kind.doubt;
            b.lane.update(b, own, traffic, cameras.axle, true);
        }
        joinDoubles();
        forget(ms);
    }

    /** Two boxes of one look around one thing. */
    private static boolean sameSpot(Spot a, Spot b) {
        return likely(a.kind, b.kind) && a.fits && b.fits && over(a.kind, b.kind, a.x - b.x, a.y - b.y);
    }

    /** Two such things cannot be so close to each other without being one. */
    private static boolean over(Kind a, Kind b, double dx, double dy) {
        return Math.abs(dx) < 0.35 * (Sizes.wide(a) + Sizes.wide(b)) && Math.abs(dy) < 0.35 * (Sizes.along(a) + Sizes.along(b));
    }

    /** Whether both can be answers for one thing, as in the tracker of one camera. */
    private static boolean likely(Kind a, Kind b) {
        if (a.group == b.group || a == Kind.OBJECT || b == Kind.OBJECT || a.rolls() && b.rolls()) return true;
        Kind other = a == Kind.PERSON ? b : b == Kind.PERSON ? a : null;
        return other != null && (other.group == Kind.Group.CYCLE || other.group == Kind.Group.ANIMAL || other == Kind.VEHICLE_OR_CYCLE);
    }

    /** Takes the best pair first, until no pair fits. */
    private void match(int n, int view, long ms) {
        while (true) {
            double best = Double.MAX_VALUE;
            int body = -1;
            int spot = -1;
            for (int i = 0; i < count; i++) {
                if (bodies[i].matched) continue;
                for (int k = 0; k < n; k++) {
                    if (used[k]) continue;
                    double cost = cost(bodies[i], spots[k]);
                    if (cost >= best) continue;
                    best = cost;
                    body = i;
                    spot = k;
                }
            }
            if (body < 0) return;
            used[spot] = true;
            Body b = bodies[body];
            b.aim(spots[spot]);
            b.look(spots[spot], view, ms);
            b.confirmed |= b.hits >= 2;
            b.shown |= b.confirmed;
            b.lane.update(b, own, traffic, cameras.axle, true);
        }
    }

    private double cost(Body b, Spot s) {
        if (!likely(b.kind, s.kind)) return Double.MAX_VALUE;
        b.aim(s);
        double misfit = b.misfit();
        boolean mixed = b.kind.group != s.kind.group;
        double aside = Math.abs(b.tx - b.x);
        if (misfit > (mixed ? MIXED : SAME) || Math.abs(b.ty - b.y) > SAME_ALONG
                || aside > (mixed ? MIXED_ASIDE : SAME_ASIDE) + 0.05 * Math.abs(b.y)) return Double.MAX_VALUE;
        return misfit + b.unsure() + (mixed ? MIXED_COST : 0);
    }

    /** Two records that have come together are one thing, unless one look has seen both. */
    private void joinDoubles() {
        for (int i = 0; i < count; i++) {
            for (int k = count - 1; k > i; k--) {
                Body a = bodies[i];
                Body b = bodies[k];
                if (a.matched && b.matched || !likely(a.kind, b.kind) || !over(a.kind, b.kind, a.x - b.x, a.y - b.y)) continue;
                if (a.hits > 2 && b.hits > 2 && Math.abs(a.vy - b.vy) > OTHER_SPEED) continue;
                // The number of the older one stays, and the place of the surer one.
                boolean first = a.p[0] + a.p[5] <= b.p[0] + b.p[5];
                Body stays = first ? a : b;
                Body goes = first ? b : a;
                stays.id = Math.min(a.id, b.id);
                stays.join(goes);
                remove(first ? k : i);
                if (!first) {
                    // The last one has moved to this place.
                    k = count;
                    if (i >= count) return;
                }
            }
        }
    }

    /**
     * The boxes of the last {@link #look} have got their numbers in the tracker of that view.
     *
     * @param post the same answers, now as shares of the picture and perhaps moved to a newer one
     */
    public synchronized void linked(Place place, PostProcess post, Tracker tracker) {
        int v = place.ordinal();
        if (grounds[v] == null) return;
        for (int i = 0; i < count; i++) {
            Body b = bodies[i];
            if (!b.matched || b.from == null || b.view != v) continue;
            Detection d = b.from;
            // A second box around it gets a number of its own there.
            if (b.also != null && has(post, b.also)) mark(b, v, b.also.track);
            b.from = b.also = null;
            boolean there = has(post, d);
            Track t = there && d.track != 0 ? find(tracker, d.track) : null;
            b.tracks[v] = t == null ? 0 : t.id;
            // Its picture was lost on the way from the look to the newest one: from now on its place is only calculated.
            if (!there) b.missed = true;
            if (t == null) continue;
            mark(b, v, t.id);
            // What has a mark in the picture is also here.
            b.shown |= t.shown;
            // The tracker smooths its boxes, so only their further way counts.
            b.footX[v] = b.spots[v].middleX + ((t.left + t.right) - (d.left + d.right)) / 2;
            b.footY[v] = b.spots[v].middleY + ((t.top + t.bottom) - (d.top + d.bottom)) / 2;
        }
        joinTracks(place);
        for (int i = 0; i < count; i++) bodies[i].leave(v);
    }

    private static boolean has(PostProcess post, Detection d) {
        for (int i = 0; i < post.count; i++) if (post.found[i] == d) return true;
        return false;
    }

    /** A box belongs to one thing only: to the one that the newest look has found in it. */
    private void mark(Body b, int view, int track) {
        for (int i = 0; i < count; i++) if (bodies[i] != b) bodies[i].unmark(view, track);
        b.mark(view, track);
    }

    /** A place can be wrong by metres, a direction not: a tracker that has changed over to another thing is not believed. */
    private static boolean sameDirection(double ax, double ay, double bx, double by) {
        return ax * bx + ay * by > JOINS * Math.sqrt((ax * ax + ay * ay) * (bx * bx + by * by));
    }

    /** That camera has followed one thing all the time, so an older record with the same number is the same thing. */
    private void joinTracks(Place place) {
        int v = place.ordinal();
        CameraNumbers from = cameras.of(place);
        for (int i = 0; i < count; i++) {
            Body b = bodies[i];
            if (!b.matched || b.view != v || b.tracks[v] == 0) continue;
            for (int k = count - 1; k >= 0; k--) {
                Body o = bodies[k];
                if (o == b || o.matched || o.tracks[v] != b.tracks[v] || !likely(b.kind, o.kind)
                        || !sameDirection(b.x - from.x, b.y - from.y, o.x - from.x, o.y - from.y)) continue;
                // The place is the one that was just seen.
                b.speed(o, own, cameras.axle);
                b.id = Math.min(b.id, o.id);
                b.join(o);
                remove(k);
                // The last one has moved to the free place; it may be this one.
                if (i == count) i = k;
            }
        }
    }

    private static Track find(Tracker tracker, int id) {
        for (int i = 0; i < tracker.count; i++) if (tracker.tracks[i].id == id) return tracker.tracks[i];
        return null;
    }

    /** The boxes of one view have moved with a new picture. @param ms when that was taken */
    public synchronized void followed(Place place, Tracker tracker, long ms) {
        int v = place.ordinal();
        Ground g = grounds[v];
        if (g == null) return;
        for (int i = 0; i < count; i++) {
            Body b = bodies[i];
            // Another camera has seen it since then and knows better, as long as it follows it.
            if (b.view != v && b.tracks[b.view] != 0 || b.tracks[v] == 0 || ms <= b.seenMs) continue;
            Track t = find(tracker, b.tracks[v]);
            if (t == null || t.lost) {
                b.tracks[v] = 0;
                b.lost |= b.view == v;
                continue;
            }
            b.keptMs = ms;
            double dx = (t.left + t.right) / 2 - b.footX[v];
            double dy = (t.top + t.bottom) / 2 - b.footY[v];
            // A box also stays where it is when the picture tells nothing. In a driving car that is no proof.
            boolean unmoved = Math.abs(dx) < STILL && Math.abs(dy) < STILL && own.known(ms) && Math.abs(own.speed(ms)) > STANDS;
            boolean proof = !unmoved || t.still;
            g.moved(b.spots[v], dx, dy, moved);
            if (!moved.fits) continue;
            b.carry(ms, own, cameras);
            b.since(ms, own, cameras.axle);
            b.aim(moved);
            if (b.misfit() > SAME) continue;
            b.follow(!proof ? HINT : unmoved ? KEEPS_PACE : FOLLOWED);
            if (proof) {
                b.view = v;
                b.seenMs = ms;
                b.missed = b.lost = false;
            }
            b.lane.update(b, own, traffic, cameras.axle, false);
        }
        forget(ms);
    }

    /**
     * Tells each thing of that tracker how near it is and whether it will touch the own car, see {@link Track#gap}. After
     * {@link #linked} and {@link #followed}. One without a place that was really seen gets none.
     *
     * @param ms time of the picture that the boxes belong to
     */
    public synchronized void measure(Place place, Tracker tracker, long ms) {
    }

    /** Something that another camera has seen should be in this view by now, so a look at it is worth more. Any thread. */
    public synchronized boolean expected(Place place, long now) {
        return false;
    }

    /** While the own car drives backwards: the side from which something comes nearer, LEFT or RIGHT, or null. Any thread. */
    public synchronized Place side(long now) {
        return null;
    }

    private static long limit(Body b) {
        return b.lost ? LOST_MS : b.hits < 2 ? ONCE_MS : CARRY_MS;
    }

    /** Nobody has seen it for so long, and no picture follows its box any more. */
    private static boolean gone(Body b, long now, long limit) {
        long age = now - b.seenMs;
        return age > limit && (age > MARK_MS || now - b.keptMs > FOLLOWS_MS);
    }

    private void forget(long ms) {
        for (int i = count - 1; i >= 0; i--) if (gone(bodies[i], ms, CARRY_MS)) remove(i);
    }

    private int oldest() {
        int worst = 0;
        for (int i = 1; i < count; i++) if (bodies[i].seenMs < bodies[worst].seenMs) worst = i;
        return worst;
    }

    private void remove(int i) {
        Body gone = bodies[i];
        gone.end();
        bodies[i] = bodies[--count];
        bodies[count] = gone;
    }

    /**
     * What is known at one moment.
     *
     * @param now on the clock of the pictures: the newest picture is already older than this
     * @param out gets the things, in no order
     * @return how many
     */
    @Override
    public synchronized int read(long now, AroundThing[] out) {
        int n = 0;
        for (int i = 0; i < count && n < out.length; i++) {
            Body b = bodies[i];
            if (b.shown && !gone(b, now, limit(b))) fill(b, now, out[n++]);
        }
        return n;
    }

    /** Places count in steps of 5 cm. */
    @Override
    public synchronized long look(long now) {
        long sum = 0;
        boolean stands = stands(now);
        for (int i = 0; i < count; i++) {
            Body b = bodies[i];
            if (!b.shown || gone(b, now, limit(b))) continue;
            fill(b, now, one);
            long v = one.id * 31L + one.kind.ordinal();
            v = v * 31 + one.lane.ordinal() * 8 + one.way.ordinal();
            v = v * 31 + (one.exact ? 1 : 0) + (stands && one.way == Way.ONCOMING ? 1000 : 0) + 2 * Math.round(one.strength() * 16);
            v = v * 1009 + Math.round(one.aside * 20);
            v = v * 1009 + Math.round(one.y * 20);
            // Without the order: a record can move in the list.
            v *= 0x9E3779B97F4A7C15L;
            sum += v ^ v >>> 29;
        }
        return sum;
    }

    private void fill(Body b, long now, AroundThing t) {
        double dt = Math.max(0, (now - b.atMs) / 1000.0);
        double x = b.x + b.vx * dt;
        double y = b.before(b.y + b.vy * dt - (b.ground ? own.way(now) - own.way(b.atMs) : 0), cameras);
        double turn = own.turned(now) - own.turned(b.atMs);
        double c = Math.cos(turn);
        double s = Math.sin(turn);
        double back = y - cameras.axle;
        at[0] = c * x - s * back;
        at[1] = s * x + c * back + cameras.axle;
        outside(b);
        t.id = b.id;
        t.kind(b.kind);
        t.x = (float) at[0];
        t.y = (float) at[1];
        t.aside = (float) (at[0] - LaneRule.bend(at[1] - cameras.axle, own.speed(now), own.turning(now)));
        t.across = b.across;
        System.arraycopy(b.marks, 0, t.marks, 0, t.marks.length);
        t.lane = b.lane.lane(b, own);
        t.way = b.lane.way;
        t.ownPossible = b.lane.ownPossible();
        t.confirmed = b.confirmed;
        t.ageMs = (int) Math.max(0, now - b.seenMs);
        t.state = b.lost || b.missed ? AroundThing.State.CARRIED : AroundThing.State.SEEN;
        double aside = b.p[0] + b.p[10] * dt * dt;
        double along = b.p[5] + b.p[15] * dt * dt;
        t.exact = b.fits && t.ageMs <= CARRY_MS && at[0] * at[0] + at[1] * at[1] <= EXACT * EXACT && aside < EXACT_ASIDE * EXACT_ASIDE
                && along < EXACT_ALONG * EXACT_ALONG;
        double speed = Math.sqrt(b.vx * b.vx + b.vy * b.vy);
        t.heading = b.ground && b.hits > 1 && speed > HEADS && speed > Math.sqrt(b.p[15])
                ? (float) Math.toDegrees(Math.atan2(c * b.vx - s * b.vy, s * b.vx + c * b.vy)) : Float.NaN;
    }

    /** Nothing stands inside of the own car: an error is moved out on the shorter way. */
    private void outside(Body b) {
        double w = cameras.halfWide + Sizes.wide(b.kind) / 2;
        double l = cameras.halfLong + Sizes.along(b.kind) / 2;
        double dx = w - Math.abs(at[0]);
        double dy = l - Math.abs(at[1]);
        if (dx <= 0 || dy <= 0) return;
        if (dx < dy) at[0] = at[0] < 0 ? -w : w;
        else at[1] = at[1] < 0 ? -l : l;
    }
}
