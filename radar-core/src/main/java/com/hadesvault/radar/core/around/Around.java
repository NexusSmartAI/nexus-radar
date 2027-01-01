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

import java.util.Arrays;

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
    /** What drives out of one view into another one waits so long for the next look there. */
    static final long NEXT_MS = 2500;
    /** Longer, up to the first, while its box is still followed in a picture: at least every so often. A side can wait long for its next look. */
    static final long MARK_MS = 5000, FOLLOWS_MS = 700;
    /** Exact places end here, in metres. */
    static final double EXACT = 10;
    /** And when the usual error is bigger, aside and along. */
    private static final double EXACT_ASIDE = 0.8, EXACT_ALONG = 2;
    /** A look belongs to a thing up to this squared error, up to so many metres aside and along. */
    private static final double SAME = 11, SAME_ASIDE = 2.5, SAME_ALONG = 14;
    /** Up to this one it can still be another end of the same vehicle, when one shape explains both. Worse than every usual cost. */
    private static final double OTHER_END = 60;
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
    /** Two boxes of one look are only compared when their places are as near as this, aside and along. */
    private static final double TWO_ASIDE = 8, TWO_ALONG = 16;
    /** So long a vehicle that may be a double is not drawn. */
    private static final long WAIT_MS = 1600;
    /** Cosine of the angle between two records that can be one thing for the camera that followed it. */
    private static final double JOINS = 0.94;
    /** So many degrees beside its box a thing is another one: more than all errors of a place, but less than another side of the car. */
    private static final double BESIDE_BOX = 20;
    /** From here on the direction of a movement is the direction of the thing. */
    private static final double HEADS = 2;
    /** Two answers of GPS above this speed count more than pictures that seem to stand; one can be an error. In km/h. */
    private static final float SURELY_DRIVES = 5;
    /** What the pictures say about the own car is believed for so long. */
    private static final long STANDS_MS = 2000;
    /** With a bigger error along that line nobody knows whether it comes nearer. Metres per second. */
    private static final double NO_SPEED = 3;
    /** So much of the error of a speed counts for a person or a two-wheeler that the pictures have proved to move. */
    private static final double PROVED = 0.5;
    /** Not less than this between two things, in metres: then they touch. */
    private static final double TOUCH = 0.05;
    /** Metres, the fewest possible ones, to the side of a bus whose lower edge hangs above the road; and seconds until something is near. */
    private static final double HANGS = 1.5, SOON = 3;
    /** So near to a camera, in metres, the detector finds nearly everything; what leaves that part goes on a bit farther. */
    private static final double GOOD = 7, LEFT_IT = 10;
    /** So much of a thing must stand on road that a camera sees, see {@link CameraNumbers#sees(double, double, double, double)}. */
    private static final double ENOUGH = 0.4;
    /** Another camera has seen it for the last time so long ago. */
    private static final long UNSEEN_MS = 500;
    /** What comes nearer beside or behind the car that drives backwards: from here to there, not in its way, and so fast. */
    private static final double BEHIND = -14, AHEAD = 6, BESIDE = 0.8, COMES = 0.7;
    /** The point behind the car that it drives to, in metres from the middle of the car. */
    private static final double BACK_TO = -4;
    /** A side is kept at least so long, and forgotten so long after nothing comes any more. */
    private static final long SIDE_MS = 2000, NO_SIDE_MS = 3000;

    private static final Place[] PLACES = Place.values();

    private final CarCameras cameras;
    private final Ground[] grounds = new Ground[PLACES.length];
    private final WideView[] views = new WideView[grounds.length];
    private final OwnWay own = new OwnWay();
    private final Course course = new Course();
    private final Spot[] spots = new Spot[PostProcess.MAX];
    private final Spot moved = new Spot();
    private final boolean[] used = new boolean[PostProcess.MAX];
    private final double[] costs = new double[MAX * PostProcess.MAX];
    final Body[] bodies = new Body[MAX];
    int count;
    private int nextId = 1;
    private Traffic traffic;
    /** Until then the pictures say that the own car stands, and so many answers of GPS in a row have said that it surely drives. */
    private long picturesStandMs = Long.MIN_VALUE;
    private int driven;
    /** The own car stands, at the newest moment that anything here belongs to. */
    private boolean stands;
    private long newestMs = Long.MIN_VALUE;
    /** See {@link #side}. */
    private Place side;
    private long sideMs, comesMs;
    /** The newest picture of each view that the detector has looked at. */
    private final long[] lookedMs = new long[PLACES.length];
    private final double[] at = new double[2];
    private final Twins twins;
    private final AroundThing one = new AroundThing();

    public Around(CarCameras cameras, Traffic traffic) {
        this.cameras = cameras;
        twins = new Twins(cameras);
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
        kmh = standing(kmh, ms);
        own.speed(ms, backwards ? -kmh : kmh);
        own.turn(ms, course.turn(bearing, kmh, backwards, takenMs));
    }

    /** @param kmh negative backwards, NaN when not known. @param ms when it was measured, on the clock of the pictures */
    public synchronized void speed(float kmh, long ms) {
        own.speed(ms, standing(kmh, ms));
    }

    /** GPS says 1 to 4 km/h now and then although the car stands, and comes a second late. */
    private float standing(float kmh, long ms) {
        // NaN is not above anything.
        driven = Math.abs(kmh) > SURELY_DRIVES ? driven + 1 : 0;
        return !Float.isNaN(kmh) && driven < 2 && ms < picturesStandMs ? 0 : kmh;
    }

    /**
     * What the pictures say about the own car, see {@link OwnStill}.
     *
     * @param stands false: they say nothing, and never that it drives. Always false while reversing
     * @param ms     when the picture was taken
     */
    public synchronized void still(boolean stands, long ms) {
        picturesStandMs = stands ? ms + STANDS_MS : Long.MIN_VALUE;
        if (stands && driven < 2 && own.known(ms) && own.speed(ms) != 0) own.speed(ms, 0);
    }

    /** The newest moment decides, not that of a look, which can be much older. */
    private void newest(long ms) {
        newestMs = Math.max(newestMs, ms);
        boolean was = stands;
        stands = own.known(newestMs) && Math.abs(own.speed(newestMs)) <= STANDS;
        if (stands == was) return;
        for (int i = 0; i < count; i++) {
            Body b = bodies[i];
            // Who was seen to drive goes on when the own car stops.
            if (stands) b.moves = b.drives(HEADS);
            else b.leave();
        }
    }

    /** @param degrees in a second, to the right; NaN when not known */
    public synchronized void turn(float degrees, long ms) {
        own.turn(ms, degrees);
    }

    public synchronized void clear() {
        while (count > 0) remove(count - 1);
        twins.clear();
        Arrays.fill(lookedMs, 0);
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
        lookedMs[v] = ms;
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
            s.tall = Tall.bus(place, d, s.kind);
            s.nearest = Tall.nearest(place, d, s.kind, s.low, cameras.of(place).height);
            // The boxes come with the best score first.
            boolean known = false;
            for (int k = 0; k < n && !known; k++) {
                known = sameSpot(spots[k], s);
                if (known && spots[k].also == null) spots[k].also = d;
            }
            if (!known) used[n++] = false;
        }
        newest(ms);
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
            if (stands) b.hold(s, v);
            double far = Math.sqrt(s.x * s.x + s.y * s.y);
            b.confirmed = s.kind.moves() && s.fits && far < NEAR && s.score >= SURE + s.kind.doubt;
            b.shown = b.confirmed || s.score >= start + CLEAR + s.kind.doubt;
            b.lane.update(b, own, traffic, cameras.axle, true);
        }
        joinTwins(v, ms);
        for (int i = 0; i < count; i++) {
            Body b = bodies[i];
            if (!b.matched) continue;
            Spot s = b.spots[v];
            if (b.goesOn() && s.cutLeft != s.cutRight) b.goesOnFrom(twins.ends(s, v, b.x, b.y, b.wide() / 2, b.along() / 2));
            outline(b, b.atMs);
            Outline o = b.outline;
            if (o.toAlong >= Body.LONG) b.ends(twins.ends(s, v, b.x + o.toX, b.y + o.toY, o.toWide / 2, o.toAlong / 2));
            else if (b.along() >= Body.LONG) b.ends(twins.ends(s, v, b.x, b.y, b.wide() / 2, b.along() / 2));
        }
        forget(ms);
    }

    /** Two boxes of one look around one thing. */
    private static boolean sameSpot(Spot a, Spot b) {
        return likely(a.kind, b.kind) && a.fits && b.fits && over(a.kind, a.form, b.kind, b.form, a.x - b.x, a.y - b.y);
    }

    /**
     * Two such things cannot be so close to each other without being one. Two halves of a bus are farther apart than two cars, but
     * a two-wheeler beside a bus is no part of it.
     */
    private static boolean over(Kind a, int formA, Kind b, int formB, double dx, double dy) {
        boolean both = a.group == Kind.Group.VEHICLE && b.group == Kind.Group.VEHICLE;
        double wide = both ? Sizes.wide(a, formA) + Sizes.wide(b, formB) : Sizes.wide(a) + Sizes.wide(b);
        double along = both ? Sizes.along(a, formA) + Sizes.along(b, formB) : Sizes.along(a) + Sizes.along(b);
        return Math.abs(dx) < 0.35 * wide && Math.abs(dy) < 0.35 * along;
    }

    /** Whether both can be answers for one thing, as in the tracker of one camera. */
    private static boolean likely(Kind a, Kind b) {
        if (a.group == b.group || a == Kind.OBJECT || b == Kind.OBJECT || a.rolls() && b.rolls()) return true;
        Kind other = a == Kind.PERSON ? b : b == Kind.PERSON ? a : null;
        return other != null && (other.group == Kind.Group.CYCLE || other.group == Kind.Group.ANIMAL || other == Kind.VEHICLE_OR_CYCLE);
    }

    /** Takes the best pair first, until no pair fits. */
    private void match(int n, int view, long ms) {
        // A pair that was taken changes no other one, so each cost is counted once.
        for (int i = 0; i < count; i++) for (int k = 0; k < n; k++) costs[i * PostProcess.MAX + k] = cost(bodies[i], spots[k], view, ms);
        while (true) {
            double best = Double.MAX_VALUE;
            int body = -1;
            int spot = -1;
            for (int i = 0; i < count; i++) {
                if (bodies[i].matched) continue;
                for (int k = 0; k < n; k++) {
                    if (used[k]) continue;
                    double cost = costs[i * PostProcess.MAX + k];
                    if (cost >= best) continue;
                    best = cost;
                    body = i;
                    spot = k;
                }
            }
            if (body < 0) return;
            used[spot] = true;
            Body b = bodies[body];
            Spot s = spots[spot];
            // Before the name: what this look says about the form moves the middle already.
            where(b, Math.max(ms, b.atMs));
            double x = at[0];
            double y = at[1];
            int form = b.form;
            if (s.fits) s.use(s.can(form) ? form : s.best);
            name(b, s, view);
            if (stands && !b.moves && b.comes(s, view, ms)) {
                b.carry(newestMs, own, cameras);
                b.since(ms, own, cameras.axle);
            }
            b.aim(s);
            b.look(s, view, ms, stands);
            if (b.form != form || b.goesOn()) {
                // Another form has another middle, and each end of a bus another place. The figure only slides there.
                long now = Math.max(ms, b.atMs);
                where(b, now);
                b.outline.moved(at[0] - x, at[1] - y, now);
            }
            b.confirmed |= b.hits >= 2;
            b.shown |= b.confirmed;
            b.lane.update(b, own, traffic, cameras.axle, true);
            b.crosses(stands, ms);
        }
    }

    /** The place is always that of the kind and the form that most looks say, or it would jump with each word. */
    private void name(Body b, Spot s, int view) {
        Kind was = b.kind;
        int had = b.form;
        b.vote(s);
        if (b.kind != s.kind && b.kind.group == s.kind.group) {
            s.kind = b.kind;
            grounds[view].place(s);
        }
        b.learn(s);
        if (b.kind != was || b.form != had) b.release();
    }

    private double cost(Body b, Spot s, int view, long ms) {
        if (!likely(b.kind, s.kind)) return Double.MAX_VALUE;
        if (s.fits) s.use(s.can(b.form) ? b.form : s.best);
        b.aim(s);
        double misfit = b.misfit();
        boolean mixed = b.kind.group != s.kind.group;
        double aside = Math.abs(b.tx - b.x);
        if (Math.abs(b.ty - b.y) > SAME_ALONG || aside > (mixed ? MIXED_ASIDE : SAME_ASIDE) + 0.05 * Math.abs(b.y)) return Double.MAX_VALUE;
        if (misfit > (mixed ? MIXED : SAME)) {
            // The other end of a bus has another place. Only for what nothing else takes.
            return misfit < OTHER_END && twins.explains(b, s, view, own, ms) ? OTHER_END + misfit : Double.MAX_VALUE;
        }
        // A two-wheeler beside a car is not the car, unless one of the names was wrong. A vague name fits to both.
        if (s.kind != Kind.VEHICLE_OR_CYCLE && b.kind != Kind.VEHICLE_OR_CYCLE && s.kind.group != Kind.Group.THING
                && b.kind.group != Kind.Group.THING && Twins.small(s.kind) != Twins.small(b.kind) && !twins.misnamed(b, s, view, own, ms)) {
            return Double.MAX_VALUE;
        }
        return misfit + b.unsure() + (mixed ? MIXED_COST : 0);
    }

    /** A long vehicle does not grow over what is known to be beside its near end. */
    private void outline(Body b, long ms) {
        double room = Double.MAX_VALUE;
        if (b.goesOn()) {
            int way = b.goesAhead(cameras.halfLong) ? 1 : -1;
            for (int i = 0; i < count; i++) {
                Body o = bodies[i];
                if (o == b || !o.shown || (o.y - b.y) * way <= 0 || Math.abs(o.x - b.x) >= (Sizes.wide(b.kind, Sizes.BUS) + o.wide()) / 2) continue;
                room = Math.min(room, (o.y - b.y) * way - o.along() / 2 + b.along() / 2);
            }
        }
        b.outline(room, ms);
    }

    /** Two records that one shape explains are one thing, unless a look has just seen both, see {@link Twins}. */
    private void joinTwins(int view, long ms) {
        for (int i = 0; i < count; i++) {
            Body a = bodies[i];
            if (!a.matched) continue;
            a.twin = 0;
            for (int k = 0; k < i; k++) {
                Body b = bodies[k];
                if (b.matched && Math.abs(a.x - b.x) < TWO_ASIDE && Math.abs(a.y - b.y) < TWO_ALONG) twins.both(a, b, view, ms);
            }
        }
        twins.look();
        for (int i = 0; i < count; i++) {
            for (int k = i + 1; k < count; k++) {
                Body a = bodies[i];
                Body b = bodies[k];
                if (!a.matched && !b.matched) continue;
                int say = twins.test(a, b, own, ms);
                if (say == Twins.PERHAPS) wait(a, b, ms);
                if (say != Twins.ONE) continue;
                join(i, k, ms);
                // Everything is different now, and there is one less.
                i = -1;
                break;
            }
        }
    }

    /** A vehicle that has just come and may be the other one is not drawn beside it until the next looks have told. */
    private static void wait(Body a, Body b, long ms) {
        boolean first = a.hits < b.hits || a.hits == b.hits && a.id > b.id;
        Body young = first ? a : b;
        if (young.hits > 1 || Twins.small(young.kind) || Twins.small(young.spots[young.view].kind)) return;
        young.twin = (first ? b : a).id;
        // Once in its life: a doubt that comes back does not begin the time again.
        if (young.twinMs == Spot.NEVER) young.twinMs = ms;
    }

    /** The number of the older one stays, and the place of the surer one. */
    private void join(int i, int k, long ms) {
        Body a = bodies[i];
        Body b = bodies[k];
        boolean first = a.p[0] + a.p[5] <= b.p[0] + b.p[5];
        Body stays = first ? a : b;
        Body goes = first ? b : a;
        int id = Math.min(a.id, b.id);
        twins.joined(id, Math.max(a.id, b.id));
        stays.both(goes);
        double wasX = stays.x;
        double wasY = stays.y;
        if (goes.id == id && goes.shown) stays.figure(goes);
        stays.id = id;
        stays.twin = 0;
        stays.join(goes);
        stays.outline.moved(stays.x - wasX, stays.y - wasY, stays.atMs);
        if (twins.isLong) stays.goesOn(twins.y > stays.y);
        remove(first ? k : i);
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
            b.wideAt[v] = b.spots[v].boxWide + t.width() - (d.right - d.left);
            b.highAt[v] = b.spots[v].boxHigh + t.height() - (d.bottom - d.top);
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
                if (stands && o.moves && !b.moves) b.go();
                if (!stands || b.moves) b.speed(o, own, cameras.axle);
                // The number has gone from a two-wheeler to the car beside it, or back. Both stay. What the number says about the speed
                // still counts, so that no alert comes later than it did.
                if (!twins.sameSort(o, b, v, own)) continue;
                twins.joined(Math.min(b.id, o.id), Math.max(b.id, o.id));
                double x = b.x;
                double y = b.y;
                if (o.id < b.id && o.shown) b.figure(o);
                b.id = Math.min(b.id, o.id);
                // What was known for longer does not wait.
                b.twin = 0;
                b.join(o);
                b.outline.moved(b.x - x, b.y - y, b.atMs);
                remove(k);
                // The last one has moved to the free place; it may be this one.
                if (i == count) i = k;
            }
        }
    }

    /** Two records that a look has found as two. */
    boolean apart(int a, int b, long ms) {
        return twins.areApart(a, b, ms);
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
        newest(ms);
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
            if (stands && !moves(b, t, v, dx, dy, ms)) {
                b.carry(ms, own, cameras);
                b.stand();
                b.view = v;
                b.seenMs = ms;
                b.missed = b.lost = false;
                b.lane.update(b, own, traffic, cameras.axle, false);
                b.crosses(true, ms);
                continue;
            }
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
            b.crosses(stands, ms);
        }
        for (int i = 0; i < count; i++) if (bodies[i].view == v) outline(bodies[i], ms);
        forget(ms);
    }

    /** While the own car stands: whether the pictures of this view prove that the thing moves, or still do. */
    private static boolean moves(Body b, Track t, int v, double dx, double dy, long ms) {
        boolean moves = b.proof.moves(t, b.spots[v], dx, dy, t.width() - b.wideAt[v], t.height() - b.highAt[v], b.moves, ms);
        if (moves && !b.moves) b.go();
        else if (!moves && b.moves) b.release();
        b.moves = moves;
        return moves;
    }

    /**
     * Tells each thing of that tracker how near it is and whether it will touch the own car, see {@link Track#gap}. After
     * {@link #linked} and {@link #followed}. One without a place that was really seen gets none.
     *
     * @param ms time of the picture that the boxes belong to
     */
    public synchronized void measure(Place place, Tracker tracker, long ms) {
        int v = place.ordinal();
        for (int i = 0; i < tracker.count; i++) {
            Track t = tracker.tracks[i];
            t.noPlace();
            if (t.lost || grounds[v] == null) continue;
            elsewhere(grounds[v], place, t, ms);
            for (int k = 0; k < count; k++) {
                Body b = bodies[k];
                if (!b.fits || b.lost || b.missed || ms - b.seenMs > FOLLOWS_MS) continue;
                // After a join a second box of it is not the one that is followed.
                if (b.tracks[v] == t.id || Float.isNaN(t.gap) && b.both(ms) && b.marked(v, t.id)) measure(b, t, ms);
            }
            hangs(t, v);
        }
    }

    /**
     * The side of a bus can be nearer than its lower edge says, and that edge jumps from its wheels to its tail and back. So the
     * smaller gap counts, and nobody knows whether it comes nearer. The lens is at the side of the car.
     */
    private void hangs(Track t, int v) {
        for (int i = 0; i < count && !Float.isNaN(t.gap); i++) {
            Body b = bodies[i];
            // NaN is never less.
            if (b.tracks[v] != t.id || !(b.spots[v].nearest < HANGS)) continue;
            t.gap = Math.min(t.gap, (float) b.spots[v].nearest);
            if (t.reach > SOON) t.reach = Float.NaN;
        }
    }

    /**
     * The tracker can change over to another thing between two looks, and the record goes on with another camera. Then the box, and
     * its alert, must not stay with a figure on another side of the car: without a record the box is drawn at its own side.
     */
    private void elsewhere(Ground g, Place place, Track t, long ms) {
        int v = place.ordinal();
        for (int i = 0; i < count; i++) {
            Body b = bodies[i];
            if (!b.marked(v, t.id)) continue;
            where(b, ms);
            if (!g.beside(t, at[0], at[1], Math.max(b.wide(), b.along()) / 2, BESIDE_BOX)) continue;
            b.unmark(v, t.id);
            b.leave(v);
        }
    }

    private void measure(Body b, Track t, long ms) {
        where(b, ms);
        double sure = b.moves && b.kind.vulnerable ? PROVED : 1;
        t.unprotected = b.kind.vulnerable;
        measure(b, t, at[0], at[1], b.across ? b.along() : b.wide(), b.across ? b.wide() : b.along(), b.vx, b.vy, b.ground,
                sure * Math.sqrt(b.p[10]), sure * Math.sqrt(b.p[15]), ms);
        if (!b.both(ms)) return;
        // Two records have just become one. Until the next looks, the nearer of both places counts.
        float gap = t.gap;
        float reach = t.reach;
        float brake = t.brake;
        boolean inWay = t.inWay;
        goesTo(b.otherX, b.otherY, b.otherVx, b.otherVy, b.otherGround, b.otherMs, ms);
        turned(b.otherMs, ms);
        measure(b, t, at[0], at[1], b.otherWide, b.otherAlong, b.otherVx, b.otherVy, b.otherGround,
                sure * b.otherErrorX, sure * b.otherErrorY, ms);
        t.gap = Math.min(t.gap, gap);
        t.inWay |= inWay;
        // Infinite is "it does not come", and that only when both say so.
        boolean unknown = Float.isNaN(reach) || Float.isNaN(t.reach);
        if (reach < t.reach || Float.isNaN(t.reach)) {
            t.reach = reach;
            t.brake = brake;
        }
        if (unknown && t.reach == Float.POSITIVE_INFINITY) t.reach = Float.NaN;
    }

    private void measure(Body b, Track t, double x, double y, double wide, double along, double vx, double vy, boolean ground,
                         double errorX, double errorY, long ms) {
        double gx = Math.max(0, Math.abs(x) - cameras.halfWide - wide / 2);
        double gy = Math.max(0, Math.abs(y) - cameras.halfLong - along / 2);
        t.gap = (float) Math.sqrt(gx * gx + gy * gy);
        t.inWay = Math.abs(x) < cameras.halfWide + b.wide() / 2;
        t.reach = Float.NaN;
        t.brake = 0;
        // Only what is sure of the speeds counts. What is proved to move has begun with a big error, which must not make a person or
        // a two-wheeler late. For a car it would only be a warning about a speed that nobody knows.
        double cx = -Math.signum(x) * vx - errorX;
        double cy = -Math.signum(y) * (vy - (ground ? own.speed(ms) : 0)) - errorY;
        double tx = gx <= TOUCH ? 0 : cx > 0 ? gx / cx : Double.POSITIVE_INFINITY;
        double ty = gy <= TOUCH ? 0 : cy > 0 ? gy / cy : Double.POSITIVE_INFINITY;
        double reach = Math.max(tx, ty);
        // It has just been seen to move, and nobody knows how fast: that must not look like "it does not come".
        if (b.moves && reach == Double.POSITIVE_INFINITY && (gx > TOUCH && errorX > NO_SPEED || gy > TOUCH && errorY > NO_SPEED)) return;
        t.reach = (float) reach;
        t.brake = reach > 0 && reach < Double.POSITIVE_INFINITY ? (float) ((tx > ty ? cx : cy) / (2 * reach)) : 0;
    }

    /**
     * Something that another camera has seen should be in this view by now, so a look at it is worth more. Any thread.
     *
     * @param now when the picture was taken that would be looked at
     */
    public synchronized boolean expected(Place place, long now) {
        int v = place.ordinal();
        if (grounds[v] == null) return false;
        for (int i = 0; i < count; i++) {
            Body b = bodies[i];
            if (!b.shown || b.view == v || !b.kind.moves() || now - b.seenMs < UNSEEN_MS || gone(b, now)) continue;
            where(b, now);
            if (wellSeen(b, place, GOOD) && !wellSeen(b, PLACES[b.view], LEFT_IT)) return true;
        }
        return false;
    }

    /** At the place in {@link #at} enough of it is in the good part of that view. */
    private boolean wellSeen(Body b, Place place, double most) {
        CameraNumbers c = cameras.of(place);
        double dx = at[0] - c.x;
        double dy = at[1] - c.y;
        return dx * dx + dy * dy <= most * most
                && c.sees(at[0], at[1], (b.across ? b.along() : b.wide()) / 2, (b.across ? b.wide() : b.along()) / 2) >= ENOUGH;
    }

    /** While the own car drives backwards: the side from which something comes nearer, LEFT or RIGHT, or null. Time and thread as above. */
    public synchronized Place side(long now) {
        double soonest = Double.MAX_VALUE;
        Place from = null;
        for (int i = 0; i < count; i++) {
            Body b = bodies[i];
            // Without the longer time of the drawing: a place that is only calculated does not choose a view.
            if (!b.shown || !b.kind.moves() || gone(b, now, limit(b))) continue;
            where(b, now);
            if (Math.abs(at[0]) < BESIDE || at[1] > AHEAD || at[1] < BEHIND) continue;
            double dx = -at[0];
            double dy = BACK_TO - at[1];
            double far = Math.sqrt(dx * dx + dy * dy);
            double closes = (b.vx * dx + (b.vy - (b.ground ? own.speed(now) : 0)) * dy) / Math.max(0.5, far);
            if (closes < COMES || far / closes >= soonest) continue;
            soonest = far / closes;
            from = at[0] < 0 ? Place.LEFT : Place.RIGHT;
        }
        if (from != null) {
            comesMs = now;
            if (side != from && (side == null || now - sideMs >= SIDE_MS)) {
                side = from;
                sideMs = now;
            }
        } else if (now - comesMs > NO_SIDE_MS) side = null;
        return side;
    }

    private static long limit(Body b) {
        return b.lost ? LOST_MS : b.hits < 2 ? ONCE_MS : CARRY_MS;
    }

    /**
     * It has left the view that saw it, and a camera that should see it now has not looked since then. Only makes a thing stay, and
     * only in the drawing: what is calculated never starts an alert. Uses {@link #at}.
     */
    private boolean between(Body b, long now) {
        if (now - b.seenMs > NEXT_MS || b.hits < 2 || !b.fits || !b.kind.moves()) return false;
        where(b, now);
        if (wellSeen(b, PLACES[b.view], LEFT_IT)) return false;
        for (int v = 0; v < grounds.length; v++) {
            if (v != b.view && grounds[v] != null && lookedMs[v] <= b.seenMs && wellSeen(b, PLACES[v], GOOD)) return true;
        }
        return false;
    }

    private boolean gone(Body b, long now) {
        return gone(b, now, limit(b)) && !between(b, now);
    }

    /** Nobody has seen it for so long, and no picture follows its box any more. */
    private static boolean gone(Body b, long now, long limit) {
        long age = now - b.seenMs;
        return age > limit && (age > MARK_MS || now - b.keptMs > FOLLOWS_MS);
    }

    private void forget(long ms) {
        for (int i = count - 1; i >= 0; i--) if (gone(bodies[i], ms, CARRY_MS) && !between(bodies[i], ms)) remove(i);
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
            if (drawn(b, now) && !waits(b, now)) fill(b, now, out[n++]);
        }
        for (int i = 0; i < count; i++) {
            if (bodies[i].twin == 0 || !drawn(bodies[i], now) || !waits(bodies[i], now)) continue;
            // Its boxes, and an alert at them, are shown with the other one.
            for (int k = 0; k < n; k++) if (out[k].id == bodies[i].twin) out[k].also(bodies[i].marks);
        }
        return n;
    }

    private boolean drawn(Body b, long now) {
        return b.shown && !gone(b, now);
    }

    /** It may be a second record of something that is drawn already. Only ever a vehicle, and only for a moment. */
    private boolean waits(Body b, long now) {
        if (b.twin == 0 || now - b.twinMs >= WAIT_MS) return false;
        for (int i = 0; i < count; i++) {
            Body o = bodies[i];
            // Without room for its boxes there, they would stand alone in the drawing.
            if (o.id == b.twin) return o.twin == 0 && drawn(o, now) && o.hasRoom(b.marks);
        }
        return false;
    }

    /** Places count in steps of 5 cm. */
    @Override
    public synchronized long look(long now) {
        long sum = 0;
        boolean stands = stands(now);
        for (int i = 0; i < count; i++) {
            Body b = bodies[i];
            if (!drawn(b, now) || waits(b, now)) continue;
            fill(b, now, one);
            long v = one.id * 31L + one.kind.ordinal();
            v = v * 31 + one.lane.ordinal() * 8 + one.way.ordinal();
            v = v * 31 + Math.round(one.along * 10) + (one.across ? one.heading < 0 ? 2000 : 4000 : 0);
            v = v * 31 + (one.openFront ? 1 : 0) + (one.openRear ? 2 : 0);
            v = v * 31 + (one.exact ? 1 : 0) + (stands && one.way == Way.ONCOMING ? 1000 : 0) + 2 * Math.round(one.strength() * 16);
            // How wide the ground is on which it can be, which only a rough place has.
            if (!one.exact) v = v * 31 + Math.round(Math.min(one.errorAside, 8) * 2) * 32 + Math.round(Math.min(one.errorAlong, 8) * 2);
            v = v * 1009 + Math.round(one.aside * 20);
            v = v * 1009 + Math.round(one.y * 20);
            // Without the order: a record can move in the list.
            v *= 0x9E3779B97F4A7C15L;
            sum += v ^ v >>> 29;
        }
        return sum;
    }

    /** Its place at that moment, in {@link #at}. */
    private void where(Body b, long now) {
        goesTo(b.x, b.y, b.vx, b.vy, b.ground, b.atMs, now);
        at[1] = b.before(at[1], cameras);
        turned(b.atMs, now);
    }

    private void goesTo(double x, double y, double vx, double vy, boolean ground, long ms, long now) {
        double dt = Math.max(0, (now - ms) / 1000.0);
        at[0] = x + vx * dt;
        at[1] = y + vy * dt - (ground ? own.way(now) - own.way(ms) : 0);
    }

    private void turned(long ms, long now) {
        double turn = own.turned(now) - own.turned(ms);
        double c = Math.cos(turn);
        double s = Math.sin(turn);
        double x = at[0];
        double back = at[1] - cameras.axle;
        at[0] = c * x - s * back;
        at[1] = s * x + c * back + cameras.axle;
    }

    private void fill(Body b, long now, AroundThing t) {
        double dt = Math.max(0, (now - b.atMs) / 1000.0);
        double turn = own.turned(now) - own.turned(b.atMs);
        double c = Math.cos(turn);
        double s = Math.sin(turn);
        where(b, now);
        Outline o = b.outline;
        o.at(now);
        at[0] += o.x;
        at[1] += o.y;
        outside(o.wide, o.along);
        t.id = b.id;
        t.kind(b.kind);
        t.x = (float) at[0];
        t.y = (float) at[1];
        t.aside = (float) (at[0] - LaneRule.bend(at[1] - cameras.axle, own.speed(now), own.turning(now)));
        t.across = b.across;
        t.calm = b.held;
        t.vx = (float) b.vx;
        t.vy = (float) (b.vy - (b.ground ? own.speed(now) : 0));
        t.wide = (float) o.wide;
        t.along = (float) o.along;
        t.openFront = b.open(Twins.FRONT);
        t.openRear = b.open(Twins.REAR);
        System.arraycopy(b.marks, 0, t.marks, 0, t.marks.length);
        t.lane = b.lane.lane(b, own);
        t.way = b.lane.way;
        t.ownPossible = b.lane.ownPossible();
        t.confirmed = b.confirmed;
        t.ageMs = (int) Math.max(0, now - b.seenMs);
        t.state = b.lost || b.missed || gone(b, now, limit(b)) ? AroundThing.State.CARRIED : AroundThing.State.SEEN;
        double aside = b.p[0] + b.p[10] * dt * dt;
        double along = b.p[5] + b.p[15] * dt * dt;
        t.exact = b.fits && t.ageMs <= CARRY_MS && at[0] * at[0] + at[1] * at[1] <= EXACT * EXACT && aside < EXACT_ASIDE * EXACT_ASIDE
                && along < EXACT_ALONG * EXACT_ALONG;
        t.errorAside = (float) Math.ceil(2 * Math.sqrt(aside)) / 2;
        t.errorAlong = (float) Math.ceil(2 * Math.sqrt(along)) / 2;
        double speed = Math.sqrt(b.vx * b.vx + b.vy * b.vy);
        t.speed = b.ground && b.hits > 1 && !b.held ? (float) speed : Float.NaN;
        t.heading = b.across ? b.vx < 0 ? -90 : 90 : b.ground && b.hits > 1 && speed > HEADS && speed > Math.sqrt(b.p[15])
                ? (float) Math.toDegrees(Math.atan2(c * b.vx - s * b.vy, s * b.vx + c * b.vy)) : Float.NaN;
    }

    /** Nothing stands inside of the own car: an error is moved out on the shorter way. */
    private void outside(double wide, double along) {
        double w = cameras.halfWide + wide / 2;
        double l = cameras.halfLong + along / 2;
        double dx = w - Math.abs(at[0]);
        double dy = l - Math.abs(at[1]);
        if (dx <= 0 || dy <= 0) return;
        if (dx < dy) at[0] = at[0] < 0 ? -w : w;
        else at[1] = at[1] < 0 ? -l : l;
    }
}
