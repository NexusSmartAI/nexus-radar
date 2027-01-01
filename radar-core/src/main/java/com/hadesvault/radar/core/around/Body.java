/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Kind;

/**
 * One thing around the car: its place and its speed over the ground in the axes of the own car, and how sure they are (a
 * Kalman filter with four numbers). Reused; no memory is taken after the start.
 */
final class Body {
    /** Usual change of its speed in metres per second, each second: aside, and along. */
    private static final double SWERVES = 0.8, SPEEDS_UP = 2.5;
    /** Metres that a place gets less sure in a second for each metre of distance: the road is not flat and the car nods. */
    private static final double NODS = 0.02;
    /** Two looks with less time between them say nothing about a speed. */
    private static final double APART_S = 0.25;
    /** How sure the first guess of the speeds is: it can stand, or be as fast as any vehicle. */
    private static final double ASIDE = 1.2, ALONG = 9;
    /** The same aside when a picture has just proved that it moves: before a car that stands, it can also cross. And for what stands. */
    private static final double STARTS_ASIDE = 6, RESTS = 0.3;
    /** And when the own car sets off: what stood beside it stands or sets off too, but nothing is fast at once. */
    private static final double SETS_ASIDE = 0.5, SETS_ALONG = 2;
    /** What stands gets another place only when that is so many metres away, and so many more for each metre of distance. */
    private static final double STAYS = 0.35, STAYS_GROWS = 0.04;
    /** Usual errors that a form has when it does not fit at all, how fast looks are learned, and so much better must another be. */
    private static final float NOT = 15, LEARNS = 0.35f, BETTER = 1.5f;
    /** It drives across only after so long and so many metres, and until so long after the last time that it seemed so. */
    private static final long CROSS_MS = 700, CROSSED_MS = 1500;
    private static final double CROSS_WAY = 1.5;

    /** So many boxes of one view can belong to it: the one that is followed now, and others that still stand there. */
    static final int MARKS = 3;

    /** So many looks at something as high and wide as only a bus or a lorry is prove that it is one. */
    private static final int TALL_LOOKS = 2;
    /** Shorter than this is no long vehicle. */
    static final float LONG = 6;
    /** After a join the place of the other record still counts for alerts for so long, so that none goes or comes later by it. */
    private static final long BOTH_MS = 1000;

    /** So many votes for a two-wheeler make a person a rider: one good look. */
    private static final float RIDES = 0.4f;
    private static final Kind[] KINDS = Kind.values();

    int id;
    Kind kind;
    private final float[] votes = new float[KINDS.length];
    float score;
    double x, y, vx, vy;
    /** Covariance of x, y, vx, vy. */
    final double[] p = new double[16];
    private final double[] h = new double[16];
    /** The place that it is compared with, see {@link #aim}. */
    private double txx, txy, tyy;
    double tx, ty;
    /** From the moment of a picture to that of this record: seconds, own way, and own turn, see {@link #since}. */
    private double sinceS, sinceWay, sinceCos = 1, sinceSin;
    /** The own speed that was taken off last. */
    private double taken;
    private double axle;
    /** How sure the place was after the last look. */
    private double lookX, lookY;
    /** Where that look saw it, and when. */
    private double sawX, sawY;
    private long sawMs;
    /** The place is of this moment. */
    long atMs;
    long firstMs;
    /** The last picture in which it was seen, or followed. */
    long seenMs;
    /** The newest picture in which the tracker still had its box, also when that said nothing about its place. */
    long keptMs;
    int hits;
    boolean confirmed, shown;
    /** Its picture was lost, and no other camera has it yet. */
    boolean lost;
    /** The last look at the view where it was seen last did not find it. */
    boolean missed;
    /** It drives across the road, see {@link #crosses}. */
    boolean across;
    private long crossMs, crossedMs;
    private double crossX;
    /** Its {@link Sizes#FORMS form}, and how badly each one has fitted lately. */
    int form;
    private final float[] misses = new float[Sizes.FORMS];
    /** While the own car stands: the pictures have proved that it moves. Without that it stands too. */
    boolean moves;
    /** It stands, at the place that the {@link Votes} have found. */
    boolean held;
    /** The last look gave a place that fits. */
    boolean fits;
    /** Its speed is the one over the ground; else the one against the own car, because the own speed was not known. */
    boolean ground;
    /** The last look at each view: the angles there, the number in the tracker of that view, and where its foot was. */
    final Spot[] spots = {new Spot(), new Spot(), new Spot(), new Spot(), new Spot(), new Spot()};
    final int[] tracks = new int[spots.length];
    /** The same with those from before, the newest first. */
    final int[] marks = new int[spots.length * MARKS];
    final double[] footX = new double[spots.length];
    final double[] footY = new double[spots.length];
    /** Sides of its box in the tracker of that view, as they were in that look. */
    final double[] wideAt = new double[spots.length];
    final double[] highAt = new double[spots.length];
    /** The view that saw it last. */
    int view;
    /** Only during a look: it was seen in it, in this box. */
    boolean matched;
    Detection from, also;
    final LaneRule lane = new LaneRule();
    final Votes places = new Votes(spots.length);
    final Proof proof = new Proof();
    /** How it is drawn. */
    final Outline outline = new Outline();
    private int tallLooks, lowLooks;
    /** The {@link Twins#ends ends} of it that were ever seen. */
    private int ends;
    /** Proved to be as long as a bus. Only the drawing grows with it; {@link #form} stays what fits best. */
    private boolean goesOn;
    /** It goes on ahead, or else behind, of what is known of it. */
    private boolean goesAhead;
    /** It may be the thing with this number, so a drawing waits until then, see {@link Twins#PERHAPS}. */
    int twin;
    long twinMs;
    /** When another record was joined to this one last, and its place, speed and size. */
    long joinedMs;
    double otherX, otherY, otherVx, otherVy, otherErrorX, otherErrorY, otherWide, otherAlong;
    /** Its place is of this moment, and its speed is the one over the ground. */
    long otherMs;
    boolean otherGround;

    void begin(int id, Spot s, int view, long ms, OwnWay own) {
        this.id = id;
        for (int i = 0; i < votes.length; i++) votes[i] = 0;
        vote(s);
        // The rarer form needs more than a slightly better look.
        form = s.can(0) && s.cost[0] <= s.cost[s.best] + BETTER ? 0 : s.best;
        if (s.can(form)) s.use(form);
        x = s.x;
        y = s.y;
        vx = 0;
        // Nobody knows yet whether it stands or drives before us, so the guess is equally wrong for both.
        vy = own.known(ms) && kind.rolls() && Math.abs(x) < LaneRule.HALF ? own.speed(ms) / 2 : 0;
        for (int i = 0; i < 16; i++) p[i] = 0;
        p[0] = s.xx;
        p[1] = p[4] = s.xy;
        p[5] = s.yy;
        p[10] = ASIDE * ASIDE;
        p[15] = ALONG * ALONG;
        atMs = firstMs = seenMs = keptMs = ms;
        hits = 1;
        score = s.score;
        confirmed = shown = lost = missed = false;
        across = moves = false;
        crossMs = 0;
        for (int i = 0; i < misses.length; i++) misses[i] = miss(s, i);
        release();
        proof.clear();
        fits = s.fits;
        ground = own.known(ms);
        taken = own.speed(ms);
        lookX = p[0];
        lookY = p[5];
        sawX = x;
        sawY = y;
        sawMs = ms;
        for (int i = 0; i < tracks.length; i++) {
            tracks[i] = 0;
            spots[i].ms = Spot.NEVER;
        }
        tallLooks = lowLooks = ends = twin = 0;
        goesOn = false;
        goesAhead = y > 0;
        twinMs = Spot.NEVER;
        joinedMs = Spot.NEVER;
        outline.begin(wide(), along());
        outline(Double.MAX_VALUE, ms);
        outline.settle();
        for (int i = 0; i < marks.length; i++) marks[i] = 0;
        saw(s, view, ms);
        lane.clear();
    }

    private void saw(Spot s, int view, long ms) {
        this.view = view;
        spots[view].copy(s);
        spots[view].ms = ms;
        if (s.tall) {
            tallLooks++;
        } else if (s.notBig && !s.cutLeft && !s.cutRight && tallLooks > 0 && ++lowLooks > tallLooks + tallLooks / 2 + 1) {
            // It has become another thing, or the height was an error.
            tallLooks = lowLooks = ends = 0;
            goesOn = false;
        }
        matched = true;
        from = s.from;
        also = s.also;
    }

    /** The view with the newest look at it. */
    int newest() {
        int v = view;
        for (int i = 0; i < spots.length; i++) if (spots[i].ms > spots[v].ms) v = i;
        return v;
    }

    /** Its looks prove that it is no car. */
    boolean tall() {
        return tallLooks >= TALL_LOOKS;
    }

    /** Its looks fit best to something long, but nothing has proved it: two cars behind each other look the same. */
    private boolean onlyLooksLong() {
        return form > 1 && !goesOn && !tall();
    }

    /** Its size as far as it is proved. Gaps and alerts use {@link #wide} and {@link #along}. */
    float provedWide() {
        return onlyLooksLong() ? Sizes.wide(kind) : wide();
    }

    float provedAlong() {
        return onlyLooksLong() ? Sizes.along(kind) : along();
    }

    /** A bus or a lorry, and its place is still that of something short. */
    boolean goesOn() {
        return (goesOn || tall()) && along() < LONG && Sizes.unsure(kind);
    }

    /** Nothing shorter than a bus explains it and the record that was joined to it. */
    void goesOn(boolean ahead) {
        goesOn = true;
        goesAhead = ahead;
    }

    /** A box of it ends at only one end, and the picture cuts it off at the other side: it goes on there. */
    void goesOnFrom(int end) {
        if (end == Twins.FRONT || end == Twins.REAR) goesAhead = end == Twins.REAR;
    }

    /** What is far enough before or behind the own car is known by its near end. Beside it that stays as it was. */
    boolean goesAhead(double half) {
        if (y - along() / 2 > half) goesAhead = true;
        else if (y + along() / 2 < -half) goesAhead = false;
        return goesAhead;
    }

    /**
     * Its size in the drawing. What goes on grows away from its near end, which stays where it is. What only looks long is drawn
     * short, at the part of it that is nearest to the own car.
     *
     * @param room so much is free in that direction from the near end on
     */
    void outline(double room, long ms) {
        double w = wide();
        double l = along();
        double dx = 0, dy = 0;
        if (goesOn()) {
            double wide = Sizes.wide(kind, Sizes.BUS);
            double along = Math.max(l, Math.min(Sizes.along(kind, Sizes.BUS), room));
            dx = Math.abs(x) > w / 2 ? Math.signum(x) * (wide - w) / 2 : 0;
            dy = (goesAhead ? 1 : -1) * (along - l) / 2;
            w = wide;
            l = along;
        } else if (onlyLooksLong()) {
            double wide = provedWide();
            double along = provedAlong();
            dx = nearest(x, Math.abs(across ? l - along : w - wide) / 2);
            dy = nearest(y, Math.abs(across ? w - wide : l - along) / 2);
            w = wide;
            l = along;
        }
        outline.to(w, l, dx, dy, ms);
    }

    /** From a middle there so far towards the middle of the own car, at most. */
    private static double nearest(double from, double most) {
        return -Math.signum(from) * Math.min(Math.abs(from), most);
    }

    /** It is drawn on from where the figure of that record is, which has the same moment. Before {@link #join}. */
    void figure(Body o) {
        outline.from(o.outline, o.x - x, o.y - y, atMs);
    }

    /** One look more shows these ends of it. */
    void ends(int seen) {
        ends |= seen;
    }

    /** That end of a long vehicle was never seen. @param end {@link Twins#FRONT} or {@link Twins#REAR} */
    boolean open(int end) {
        return outline.along >= LONG && (ends & end) == 0;
    }

    /** Whether all these boxes can be told as its own ones too. */
    boolean hasRoom(int[] more) {
        for (int first = 0; first < marks.length; first += MARKS) {
            int n = 0;
            for (int i = first; i < first + MARKS; i++) n += (marks[i] != 0 ? 1 : 0) + (more[i] != 0 ? 1 : 0);
            if (n > MARKS) return false;
        }
        return true;
    }

    /** One more box of that view belongs to it. The oldest number is forgotten. */
    void mark(int view, int track) {
        if (track == 0) return;
        int first = view * MARKS;
        int i = first;
        while (i < first + MARKS - 1 && marks[i] != track) i++;
        for (; i > first; i--) marks[i] = marks[i - 1];
        marks[first] = track;
    }

    void unmark(int view, int track) {
        for (int i = view * MARKS, k = 0; k < MARKS; k++) if (marks[i + k] == track) marks[i + k] = 0;
    }

    boolean marked(int view, int track) {
        for (int i = view * MARKS, k = 0; k < MARKS; k++) if (marks[i + k] == track) return true;
        return false;
    }

    /** Its number in that view belongs to another thing now, so that picture does not follow this one any more. */
    void leave(int view) {
        int track = tracks[view];
        for (int i = view * MARKS, k = 0; k < MARKS; k++) if (marks[i + k] == track) return;
        tracks[view] = 0;
        missed |= this.view == view;
    }

    void vote(Spot s) {
        votes[s.kind.ordinal()] += s.score;
        choose();
    }

    /** The word with the most votes. Somebody with a two-wheeler is its rider, also when mostly only he is seen. */
    private void choose() {
        int best = 0;
        int cycle = -1;
        for (int i = 0; i < votes.length; i++) {
            if (votes[i] > votes[best]) best = i;
            if (KINDS[i].group == Kind.Group.CYCLE && votes[i] >= RIDES && (cycle < 0 || votes[i] > votes[cycle])) cycle = i;
        }
        kind = KINDS[KINDS[best] == Kind.PERSON && cycle >= 0 ? cycle : best];
    }

    float wide() {
        return Sizes.wide(kind, form);
    }

    float along() {
        return Sizes.along(kind, form);
    }

    private static float miss(Spot s, int i) {
        return s.can(i) ? (float) Math.min(NOT, s.cost[i]) : NOT;
    }

    /** One more look says which form it has. Its near end stays where it is, so its middle moves with the form. */
    void learn(Spot s) {
        if (!s.fits) return;
        int best = form;
        for (int i = 0; i < misses.length; i++) misses[i] += (miss(s, i) - misses[i]) * LEARNS;
        for (int i = 0; i < misses.length; i++) if (misses[i] + BETTER < misses[form] && misses[i] < misses[best]) best = i;
        if (best != form && s.can(best)) {
            if (s.can(form)) {
                x += s.at[best][0] - s.at[form][0];
                y += s.at[best][1] - s.at[form][1];
            }
            form = best;
        }
        if (s.can(form)) s.use(form);
    }

    /** Its place is free to change: the votes begin anew. */
    void release() {
        places.clear();
        held = false;
    }

    /** One look while the own car stands, at a thing that is not proved to move. */
    void hold(Spot s, int view) {
        places.add(s, view);
        hold();
    }

    private void hold() {
        if (!places.count()) return;
        double dx = places.x - x;
        double dy = places.y - y;
        double most = STAYS + STAYS_GROWS * Math.sqrt(x * x + y * y);
        if (!held || dx * dx + dy * dy > most * most) {
            x = places.x;
            y = places.y;
        }
        held = true;
        stand();
        p[0] = places.xx;
        p[1] = p[4] = places.xy;
        p[5] = places.yy;
    }

    /** It has no speed, as far as anybody can see. */
    void stand() {
        vx = vy = 0;
        speeds(RESTS, RESTS);
    }

    /** How sure its speeds are from now on, whatever its place was. */
    private void speeds(double aside, double along) {
        for (int i = 0; i < 4; i++) p[8 + i] = p[12 + i] = p[4 * i + 2] = p[4 * i + 3] = 0;
        p[10] = aside * aside;
        p[15] = along * along;
    }

    /** The picture proves that it moves: any speed is possible. */
    void go() {
        moves = true;
        release();
        speeds(STARTS_ASIDE, ALONG);
    }

    /** The looks prove it, see {@link Votes#comes}: its way since the last one tells how fast. Before {@link #aim}. */
    boolean comes(Spot s, int view, long ms) {
        if (!held || !fits || !s.fits || !places.comes(s, view) || ms <= sawMs) return false;
        go();
        x = sawX;
        y = sawY;
        atMs = sawMs;
        return true;
    }

    /** The own car sets off, so from now on nobody can say what stands by the picture alone. */
    void leave() {
        if (held) {
            release();
            speeds(SETS_ASIDE, SETS_ALONG);
        }
        moves = across = false;
        crossMs = 0;
    }

    /** It has a clear speed already. */
    boolean drives(double least) {
        double v = vx * vx + vy * vy;
        return ground && hits > 1 && v > least * least && v > 4 * Math.max(p[10], p[15]);
    }

    /**
     * Only a way over the ground that the pictures prove shows it, never the form of a box, and only while the own car stands: a
     * wrong turn of the own car would let everything cross.
     */
    void crosses(boolean stands, long ms) {
        if (stands && moves && lane.way == Way.CROSSING && kind.rolls()) {
            if (crossMs == 0) {
                crossMs = ms;
                crossX = x;
            }
            crossedMs = ms;
            across |= ms - crossMs >= CROSS_MS && Math.abs(x - crossX) >= CROSS_WAY && hits > 2;
        } else if (!stands || crossMs != 0 && ms - crossedMs > CROSSED_MS) {
            crossMs = 0;
            across = false;
        }
    }

    void end() {
        kind = null;
        hits = 0;
    }

    /** Moves it to a later moment. */
    void carry(long ms, OwnWay own, CarCameras car) {
        double dt = (ms - atMs) / 1000.0;
        if (dt <= 0) return;
        if (both(ms)) carryOther(ms, own, car.axle);
        if (held) {
            // Also its error stays: nothing has nodded or driven on.
            atMs = ms;
            ground = own.known(ms);
            taken = own.speed(ms);
            return;
        }
        double turn = own.turned(ms) - own.turned(atMs);
        x += vx * dt;
        double on = y + vy * dt - (ground ? own.way(ms) - own.way(atMs) : 0);
        y = before(on, car);
        // The car did not drive through it, so it goes as fast.
        if (y != on) vy = ground ? own.speed(ms) : 0;
        boolean known = own.known(ms);
        if (known != ground) {
            // The same movement, from now on told against something else.
            vy += known ? own.speed(ms) : -taken;
            ground = known;
        }
        if (known) taken = own.speed(ms);
        // F * P * F' for a place that moves on with its speed.
        for (int i = 0; i < 4; i++) {
            p[i] += dt * p[8 + i];
            p[4 + i] += dt * p[12 + i];
        }
        for (int i = 0; i < 4; i++) {
            p[4 * i] += dt * p[4 * i + 2];
            p[4 * i + 1] += dt * p[4 * i + 3];
        }
        grow(0, SWERVES, dt);
        grow(1, SPEEDS_UP, dt);
        double away = NODS * NODS * (x * x + y * y) * dt;
        p[0] += away;
        p[5] += away;
        if (turn != 0) rotate(Math.cos(turn), Math.sin(turn), car.axle);
        atMs = ms;
    }

    /** The same for the record that was joined to it, as long as that counts. */
    private void carryOther(long ms, OwnWay own, double axle) {
        double dt = (ms - otherMs) / 1000.0;
        if (dt <= 0) return;
        double turn = own.turned(ms) - own.turned(otherMs);
        double c = Math.cos(turn);
        double s = Math.sin(turn);
        double ox = otherX + otherVx * dt;
        double oy = otherY + otherVy * dt - (otherGround ? own.way(ms) - own.way(otherMs) : 0) - axle;
        otherX = c * ox - s * oy;
        otherY = s * ox + c * oy + axle;
        boolean known = own.known(ms);
        if (known != otherGround) {
            otherVy += known ? own.speed(ms) : -taken;
            otherGround = known;
        }
        ox = otherVx;
        otherVx = c * ox - s * otherVy;
        otherVy = s * ox + c * otherVy;
        otherMs = ms;
    }

    /** What is before or behind the own car in its way is not on the other side of it a moment later. @return where it is at most */
    double before(double on, CarCameras car) {
        if (Math.abs(x) >= car.halfWide) return on;
        double end = Math.min(Math.abs(y), car.halfLong + along() / 2);
        return y > 0 ? Math.max(on, end) : Math.min(on, -end);
    }

    private void grow(int i, double change, double dt) {
        double q = change * change * dt * dt;
        p[5 * i] += q * dt * dt / 4 + 0.02 * dt;
        p[5 * i + 2] += q * dt / 2;
        p[5 * i + 8] += q * dt / 2;
        p[5 * i + 10] += q;
    }

    /** The own car turns to the right, so everything else turns to the left around its rear axle. */
    private void rotate(double c, double s, double axle) {
        double ox = x;
        double oy = y - axle;
        x = c * ox - s * oy;
        y = s * ox + c * oy + axle;
        ox = vx;
        vx = c * ox - s * vy;
        vy = s * ox + c * vy;
        for (int i = 0; i < 4; i++) {
            for (int k = 0; k < 4; k += 2) {
                double a = p[4 * k + i];
                double b = p[4 * (k + 1) + i];
                h[4 * k + i] = c * a - s * b;
                h[4 * (k + 1) + i] = s * a + c * b;
            }
        }
        for (int i = 0; i < 4; i++) {
            for (int k = 0; k < 4; k += 2) {
                double a = h[4 * i + k];
                double b = h[4 * i + k + 1];
                p[4 * i + k] = c * a - s * b;
                p[4 * i + k + 1] = s * a + c * b;
            }
        }
    }

    /**
     * The next places come from a picture of that moment. It can be older than what is known already, because a look takes time
     * and another view may have been faster.
     */
    void since(long ms, OwnWay own, double axle) {
        sinceS = Math.max(0, (atMs - ms) / 1000.0);
        sinceWay = sinceS > 0 && ground ? own.way(atMs) - own.way(ms) : 0;
        double turn = sinceS > 0 ? own.turned(atMs) - own.turned(ms) : 0;
        sinceCos = turn == 0 ? 1 : Math.cos(turn);
        sinceSin = turn == 0 ? 0 : Math.sin(turn);
        this.axle = axle;
    }

    /** Prepares to compare it with a place: that is brought to the moment of this record, as {@link #carry} does, and is less sure. */
    void aim(Spot s) {
        double c = sinceCos;
        double n = sinceSin;
        double back = s.y - sinceWay - axle;
        // The speed is told in the axes of now already.
        tx = c * s.x - n * back + vx * sinceS;
        ty = n * s.x + c * back + axle + vy * sinceS;
        txx = c * c * s.xx - 2 * c * n * s.xy + n * n * s.yy + p[10] * sinceS * sinceS;
        txy = c * n * (s.xx - s.yy) + (c * c - n * n) * s.xy;
        tyy = n * n * s.xx + 2 * c * n * s.xy + c * c * s.yy + p[15] * sinceS * sinceS;
    }

    /** How badly the aimed place fits, in squared usual errors. */
    double misfit() {
        double xx = p[0] + txx;
        double xy = p[1] + txy;
        double yy = p[5] + tyy;
        double dx = tx - x;
        double dy = ty - y;
        return (yy * dx * dx - 2 * xy * dx * dy + xx * dy * dy) / (xx * yy - xy * xy);
    }

    /** Log of the area in which both can be; an unsure one must not win only because it fits to everything. */
    double unsure() {
        double xy = p[1] + txy;
        return Math.log((p[0] + txx) * (p[5] + tyy) - xy * xy);
    }

    /** One more look at it, after {@link #vote}, {@link #learn} and {@link #aim}. @param stands the own car does */
    void look(Spot s, int view, long ms, boolean stands) {
        if (stands && !moves) hold(s, view);
        else measure(1);
        lookX = p[0];
        lookY = p[5];
        fits = s.fits;
        score += (s.score - score) / 2;
        hits++;
        lost = missed = false;
        seenMs = Math.max(seenMs, ms);
        sawX = s.x;
        sawY = s.y;
        sawMs = ms;
        saw(s, view, ms);
    }

    /**
     * Its picture was followed. All these places lean on the same look, so they tell where it goes, but do not make its place
     * surer than that look did.
     */
    void follow(double weaker) {
        measure(weaker);
        p[0] = Math.max(p[0], lookX);
        p[5] = Math.max(p[5], lookY);
    }

    /** Takes over the aimed place. @param weaker so many times less sure than it says */
    private void measure(double weaker) {
        double xx = p[0] + txx * weaker;
        double xy = p[1] + txy * weaker;
        double yy = p[5] + tyy * weaker;
        double all = xx * yy - xy * xy;
        double dx = tx - x;
        double dy = ty - y;
        for (int i = 0; i < 4; i++) {
            // Gain for each number, kept in the rows of h.
            h[2 * i] = (p[4 * i] * yy - p[4 * i + 1] * xy) / all;
            h[2 * i + 1] = (p[4 * i + 1] * xx - p[4 * i] * xy) / all;
        }
        x += h[0] * dx + h[1] * dy;
        y += h[2] * dx + h[3] * dy;
        vx += h[4] * dx + h[5] * dy;
        vy += h[6] * dx + h[7] * dy;
        for (int k = 0; k < 4; k++) {
            double a = p[k];
            double b = p[4 + k];
            for (int i = 0; i < 4; i++) p[4 * i + k] -= h[2 * i] * a + h[2 * i + 1] * b;
        }
        // Both halves stay the same.
        for (int i = 0; i < 4; i++) for (int k = 0; k < i; k++) p[4 * i + k] = p[4 * k + i] = (p[4 * i + k] + p[4 * k + i]) / 2;
    }

    /**
     * That record is the same thing, seen before this one: from both places comes the speed. Without it one that drives as fast
     * as we do would begin anew at each look, as if it stood.
     */
    void speed(Body o, OwnWay own, double axle) {
        double dt = (sawMs - o.sawMs) / 1000.0;
        if (hits > 1 || dt < APART_S) return;
        // Where it would be now if it stood.
        double turn = own.turned(sawMs) - own.turned(o.sawMs);
        double back = o.sawY - (ground ? own.way(sawMs) - own.way(o.sawMs) : 0) - axle;
        double wasX = Math.cos(turn) * o.sawX - Math.sin(turn) * back;
        double wasY = Math.sin(turn) * o.sawX + Math.cos(turn) * back + axle;
        double error = (lookX + o.lookX) / (dt * dt);
        double part = p[10] / (p[10] + error);
        vx += part * ((sawX - wasX) / dt - vx);
        p[10] *= 1 - part;
        error = (lookY + o.lookY) / (dt * dt);
        part = p[15] / (p[15] + error);
        vy += part * ((sawY - wasY) / dt - vy);
        p[15] *= 1 - part;
    }

    /** Takes over what another record of the same thing knows. */
    void join(Body o) {
        Kind was = kind;
        int had = form;
        for (int i = 0; i < votes.length; i++) votes[i] += o.votes[i];
        choose();
        for (int i = 0; i < misses.length; i++) misses[i] = (misses[i] * hits + o.misses[i] * o.hits) / (hits + o.hits);
        // Two halves of a bus are one bus, when the looks at both say so together.
        if (misses[o.form] + BETTER < misses[form]) form = o.form;
        across |= o.across;
        if (held) {
            // When it has moved between the two, the older votes are about another place.
            boolean there = o.held && places.same(o.places);
            // Each vote is about the place of one form of one thing.
            if (kind != was || form != had) release();
            if (there && kind == o.kind && form == o.form) {
                places.take(o.places);
                if (o.firstMs < firstMs) {
                    x = o.x;
                    y = o.y;
                }
            }
            hold();
        }
        hits += o.hits;
        confirmed |= o.confirmed;
        shown |= o.shown;
        firstMs = Math.min(firstMs, o.firstMs);
        if (!matched && o.matched) {
            matched = true;
            from = o.from;
            also = o.also;
            // The box gets its number only in the view that it is from, and is followed from the angles of that same look.
            view = o.view;
            lost = o.lost;
            missed = o.missed;
            spots[view].copy(o.spots[view]);
            foot(o, view);
        }
        for (int i = marks.length - 1; i >= 0; i--) mark(i / MARKS, o.marks[i]);
        for (int i = 0; i < tracks.length; i++) {
            if (tracks[i] != 0 || o.tracks[i] == 0) continue;
            tracks[i] = o.tracks[i];
            spots[i].copy(o.spots[i]);
            foot(o, i);
        }
        // Nothing follows these, they only tell what was seen.
        for (int i = 0; i < tracks.length; i++) if (tracks[i] == 0 && o.spots[i].ms > spots[i].ms) spots[i].copy(o.spots[i]);
        tallLooks += o.tallLooks;
        lowLooks += o.lowLooks;
        ends |= o.ends;
        goesOn |= o.goesOn;
        for (int i = 0; i < tracks.length; i++) mark(i, tracks[i]);
        keptMs = Math.max(keptMs, o.keptMs);
        if (o.seenMs > seenMs) {
            seenMs = o.seenMs;
            view = o.view;
            lost = o.lost;
            missed = o.missed;
        }
    }

    /** See {@link #BOTH_MS}. */
    void both(Body o) {
        joinedMs = o.fits && !o.lost && !o.missed ? o.atMs : Spot.NEVER;
        otherMs = o.atMs;
        otherGround = o.ground;
        otherX = o.x;
        otherY = o.y;
        otherVx = o.vx;
        otherVy = o.vy;
        otherErrorX = Math.sqrt(o.p[10]);
        otherErrorY = Math.sqrt(o.p[15]);
        otherWide = o.wide();
        otherAlong = o.along();
    }

    boolean both(long ms) {
        return joinedMs != Spot.NEVER && ms - joinedMs <= BOTH_MS;
    }

    private void foot(Body o, int view) {
        footX[view] = o.footX[view];
        footY[view] = o.footY[view];
        wideAt[view] = o.wideAt[view];
        highAt[view] = o.highAt[view];
    }
}
