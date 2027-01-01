/*
 * Copyright 2027 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.source.Place;

/**
 * Whether two records are one thing. Only when one shape of a usual size explains what the cameras have seen of both, and when
 * no look has just shown them as two. A person, an animal or a two-wheeler is never a part of a vehicle. One thread only; no
 * memory is taken after the start.
 */
final class Twins {
    /** Older looks say nothing about now. */
    static final long LOOK_MS = 1600;
    /** Seen as two things in one picture, they stay two for so long. */
    static final long APART_MS = 4000;
    /** Looks of one record with less time between them are put together. */
    private static final long BURST_MS = 900, OLDEST_MS = 2500;
    /** Usual squared error for each free number, up to which one shape explains two vehicles; two small things; a wrong name. */
    private static final double VEHICLES = 4, SMALL = 0.8, SMALL_ONE = 1.5, MISNAMED = 1;
    /** A name can only be wrong so early, in looks, and while the place is known so well, in metres. */
    private static final int NEW = 3;
    private static final double KNOWN = 1;
    /** So well, and on the same ground, that one test is enough. */
    private static final double CLEARLY = 2;
    private static final int VOTES = 2;
    /** Ground between two records that can still be one thing with a place that is a little wrong, aside and along. */
    private static final double GAP_ASIDE = 0.5, GAP_ALONG = 3.5;
    /** So much of the smaller box inside the other one: two boxes around one thing. */
    private static final double INSIDE = 0.6;
    /** A rider stands on his machine: so much common width, and so little air between them. */
    private static final double ON_TOP = 0.7, AIR = 0.1;
    /** Two boxes of one two-wheeler lie so well over each other, and a rider sits so near to its middle, as a share of the wider box. */
    private static final double ONE_MACHINE = 0.9, MIDDLE = 0.25;
    /** A long shape explains more by chance, so it must fit so much better. */
    private static final double RARE = 3;
    /** Degrees: an end is where the side of a box is, and two ends are seen in different directions. */
    private static final double SEEN_THERE = 8, TELLS = 8;
    private static final int PAIRS = 96, LOOKS = 8, STEPS = 10;
    private static final long NEVER = Long.MIN_VALUE / 2;

    /** What {@link #test} says. */
    static final int NO = 0, PERHAPS = 1, ONE = 2;

    private final CameraNumbers[] cameras = new CameraNumbers[Place.values().length];
    private final double[] sin = new double[cameras.length], cos = new double[cameras.length];
    private final double axle;
    // For pairs of records: how often one shape has fitted, and when they were last seen as two or as one.
    private final int[] first = new int[PAIRS], second = new int[PAIRS], votes = new int[PAIRS];
    /** In which look they got their last vote. */
    private final int[] voted = new int[PAIRS];
    private int look;
    private final long[] apart = new long[PAIRS], together = new long[PAIRS], used = new long[PAIRS];
    // The looks that one shape must explain: seen from there, so far from the middle that is looked for, and so unsure.
    private int looks;
    private final int[] view = new int[LOOKS];
    private final Spot[] seen = new Spot[LOOKS];
    private final double[] awayX = new double[LOOKS], awayY = new double[LOOKS], unsure = new double[LOOKS];
    private double halfWide, halfLong;
    private final double[] now = new double[3 * LOOKS], aside = new double[3 * LOOKS], ahead = new double[3 * LOOKS];
    private double cost;
    private boolean nearEnd, farEnd;
    /** Result of a test that did not say no: only a long shape explains both, with its middle there. */
    boolean isLong;
    double x, y;

    Twins(CarCameras car) {
        axle = car.axle;
        for (Place p : Place.values()) {
            int i = p.ordinal();
            cameras[i] = car.of(p);
            if (cameras[i] == null) continue;
            sin[i] = Math.sin(Math.toRadians(cameras[i].turn));
            cos[i] = Math.cos(Math.toRadians(cameras[i].turn));
        }
        for (int i = 0; i < PAIRS; i++) used[i] = NEVER;
    }

    /** What is never a part of a vehicle, and is never hidden by one. */
    static boolean small(Kind k) {
        return k.group == Kind.Group.CYCLE || k.group == Kind.Group.PERSON || k.group == Kind.Group.ANIMAL || k == Kind.VEHICLE_OR_CYCLE;
    }

    private static boolean onRoad(Kind k) {
        return small(k) || k.group == Kind.Group.VEHICLE;
    }

    /** A person or an animal. Never taken for a wrong name of something else. */
    private static boolean kept(Kind k) {
        return k.group == Kind.Group.PERSON || k.group == Kind.Group.ANIMAL;
    }

    /** Another camera has just called it something small. */
    private static boolean wasSmall(Body b, long ms) {
        for (Spot s : b.spots) if (s.ms != Spot.NEVER && ms - s.ms <= OLDEST_MS && small(s.kind) && s.kind != Kind.VEHICLE_OR_CYCLE) return true;
        return false;
    }

    /** A two-wheeler was called a vehicle at first. Never a car or a bus, and never a person. */
    private static boolean misnamed(Kind little, Kind big, Body vehicle) {
        return !kept(little) && big == Kind.VEHICLE && (small(vehicle.kind) || vehicle.kind == Kind.VEHICLE && vehicle.hits <= NEW);
    }

    private int pair(int a, int b) {
        int low = Math.min(a, b);
        int high = Math.max(a, b);
        for (int i = 0; i < PAIRS; i++) if (first[i] == low && second[i] == high) return i;
        return -1;
    }

    private int pair(int a, int b, long ms) {
        int i = pair(a, b);
        if (i < 0) {
            i = 0;
            for (int k = 1; k < PAIRS; k++) if (used[k] < used[i]) i = k;
            first[i] = Math.min(a, b);
            second[i] = Math.max(a, b);
            votes[i] = voted[i] = 0;
            apart[i] = together[i] = NEVER;
        }
        used[i] = ms;
        return i;
    }

    void clear() {
        for (int i = 0; i < PAIRS; i++) {
            first[i] = second[i] = 0;
            used[i] = NEVER;
        }
    }

    /** A new look begins. */
    void look() {
        look++;
    }

    /** One look has found both. Two boxes are two things, but for one inside the other, and a rider on his machine. */
    void both(Body a, Body b, int v, long ms) {
        Spot s = a.spots[v];
        Spot t = b.spots[v];
        double wide = Math.min(s.boxRight, t.boxRight) - Math.max(s.boxLeft, t.boxLeft);
        double high = Math.min(s.boxBottom, t.boxBottom) - Math.max(s.boxTop, t.boxTop);
        double least = Math.min((s.boxRight - s.boxLeft) * (s.boxBottom - s.boxTop), (t.boxRight - t.boxLeft) * (t.boxBottom - t.boxTop));
        boolean inside = Math.max(0, wide) * Math.max(0, high) >= INSIDE * least;
        boolean small = small(s.kind);
        boolean persons = s.kind == Kind.PERSON && t.kind == Kind.PERSON;
        int i = pair(a.id, b.id, ms);
        // Of two boxes around one person the detector keeps only the better one, so two that are left are two people side by side.
        boolean rider = small && small(t.kind) && !persons && wide >= ON_TOP * Math.min(s.boxRight - s.boxLeft, t.boxRight - t.boxLeft)
                && high > -AIR * Math.min(s.boxBottom - s.boxTop, t.boxBottom - t.boxTop);
        if (small == small(t.kind) && !persons && (inside || rider) && !beside(s, t, wide)) {
            together[i] = ms;
        } else {
            apart[i] = ms;
            votes[i] = 0;
        }
    }

    /** Two machines next to each other, or somebody who stands at one, also when their boxes share much. */
    private static boolean beside(Spot s, Spot t, double common) {
        double a = s.boxRight - s.boxLeft;
        double b = t.boxRight - t.boxLeft;
        if (s.kind.group == Kind.Group.CYCLE && t.kind.group == Kind.Group.CYCLE) return common < ONE_MACHINE * Math.min(a, b);
        if (kept(s.kind) == kept(t.kind)) return false;
        boolean animal = s.kind.group == Kind.Group.ANIMAL || t.kind.group == Kind.Group.ANIMAL;
        return animal || Math.abs(s.boxLeft + s.boxRight - t.boxLeft - t.boxRight) / 2 > MIDDLE * Math.max(a, b);
    }

    /** From now on that number is a part of this one: what was known to be beside it is still beside it. */
    void joined(int stays, int gone) {
        for (int i = 0; i < PAIRS; i++) {
            if (used[i] == NEVER || first[i] != gone && second[i] != gone) continue;
            int other = first[i] == gone ? second[i] : first[i];
            long ms = used[i];
            long was = apart[i];
            used[i] = NEVER;
            first[i] = second[i] = 0;
            if (other == stays || was == NEVER) continue;
            int k = pair(stays, other, ms);
            apart[k] = Math.max(apart[k], was);
        }
    }

    /** A box around two things is common, so having been two counts more than being one after it. */
    private boolean apart(int i, long ms) {
        return i >= 0 && ms - apart[i] < APART_MS;
    }

    boolean areApart(int a, int b, long ms) {
        return apart(pair(a, b), ms);
    }

    /** What is beside a rider is beside his machine too, although they are two records. */
    private boolean besideOne(int a, int b, long ms) {
        for (int i = 0; i < PAIRS; i++) {
            if (used[i] == NEVER || together[i] < apart[i] || ms - together[i] >= APART_MS) continue;
            int other = first[i] == a || first[i] == b ? second[i] : second[i] == a || second[i] == b ? first[i] : 0;
            if (other == 0 || other == a || other == b) continue;
            if (apart(pair(other, first[i] == a || second[i] == a ? b : a), ms)) return true;
        }
        return false;
    }

    /** After a look at ms that has found at least one of them. Both records are at the same moment. */
    int test(Body a, Body b, OwnWay own, long ms) {
        double besideBy = Math.abs(a.x - b.x) - (a.wide() + b.wide()) / 2;
        double alongBy = Math.abs(a.y - b.y) - (a.along() + b.along()) / 2;
        int i = pair(a.id, b.id);
        if (besideBy > GAP_ASIDE || alongBy > GAP_ALONG) return no(i);
        int va = a.newest();
        int vb = b.newest();
        if (ms - a.spots[va].ms > LOOK_MS || ms - b.spots[vb].ms > LOOK_MS) return NO;
        Kind ka = a.spots[va].kind;
        Kind kb = b.spots[vb].kind;
        if (!onRoad(ka) || !onRoad(kb) || apart(i, ms)) return no(i);
        boolean small = small(ka) && small(kb);
        boolean misnamed = small(ka) != small(a.kind) || small(kb) != small(b.kind);
        if (small(ka) != small(kb)) {
            // One of the two names is wrong, or they are two things.
            if (!misnamed(small(ka) ? ka : kb, small(ka) ? kb : ka, small(ka) ? b : a)) return no(i);
            small = misnamed = true;
        }
        boolean one = i >= 0 && together[i] >= apart[i] && ms - together[i] < APART_MS;
        if (small) {
            // Somebody beside a two-wheeler is not its rider, and somebody beside somebody is not the same one.
            if (kept(ka) != kept(kb) && ka != Kind.VEHICLE_OR_CYCLE && kb != Kind.VEHICLE_OR_CYCLE && !one) return no(i);
            if (kept(ka) && kept(kb) && va == vb || besideOne(a.id, b.id, ms)) return no(i);
        } else if (wasSmall(a, ms) != wasSmall(b, ms)) {
            return no(i);
        }
        Body sure = a.hits > b.hits || a.hits == b.hits && a.p[15] <= b.p[15] ? a : b;
        Body other = sure == a ? b : a;
        long at = Math.max(a.atMs, b.atMs);
        looks = 0;
        add(a, a.spots[va].ms, sure, own, at);
        add(b, b.spots[vb].ms, sure, own, at);
        if (looks < 2) return NO;
        if (small(ka) != small(kb)) for (int k = 0; k < looks; k++) if (unsure[k] > KNOWN) return no(i);
        cost = Double.MAX_VALUE;
        isLong = false;
        if (small) {
            Kind k = small(sure.kind) ? sure.kind : small(other.kind) ? other.kind : small(ka) ? ka : kb;
            fit(a, b, Sizes.wide(k), Sizes.along(k));
            if (small(other.kind) && other.kind != k) fit(a, b, Sizes.wide(other.kind), Sizes.along(other.kind));
        } else {
            float w = other.provedWide();
            float l = other.provedAlong();
            fit(a, b, sure.provedWide(), sure.provedAlong());
            if (w != sure.provedWide() || l != sure.provedAlong()) fit(a, b, w, l);
            if (Sizes.unsure(a.kind) || Sizes.unsure(b.kind)) fitLong(a, b);
        }
        double miss = cost / (3 * looks - 2);
        if (miss > (misnamed ? MISNAMED : !small ? VEHICLES : one ? SMALL_ONE : SMALL)) return no(i);
        if (i < 0) i = pair(a.id, b.id, ms);
        used[i] = ms;
        boolean same = Math.abs(a.x - b.x) < 0.35 * (a.wide() + b.wide()) && Math.abs(a.y - b.y) < 0.35 * (a.along() + b.along());
        // One vote for each look, however often it is asked.
        if (voted[i] != look) votes[i] += !small && same && miss <= CLEARLY ? VOTES : 1;
        voted[i] = look;
        return votes[i] >= VOTES || one && same ? ONE : PERHAPS;
    }

    private int no(int i) {
        if (i >= 0) votes[i] = 0;
        return NO;
    }

    /** Whether a box whose name belongs to the other group can still be this record, with one of the two names wrong. */
    boolean misnamed(Body b, Spot s, int v, OwnWay own, long ms) {
        Kind k = small(s.kind) ? s.kind : b.kind;
        Kind big = small(s.kind) ? b.kind : s.kind;
        if (kept(k) || big != Kind.VEHICLE || small(s.kind) && b.hits > NEW && !small(b.spots[b.newest()].kind)) return false;
        looks = 0;
        add(b, b.spots[b.newest()].ms, b, own, b.atMs);
        add(s, v, Math.min(ms, b.atMs), b, own, b.atMs);
        for (int i = 0; i < looks; i++) if (unsure[i] > KNOWN) return false;
        cost = Double.MAX_VALUE;
        fit(b, b, Sizes.wide(k), Sizes.along(k));
        return cost / (3 * looks - 2) <= MISNAMED;
    }

    /**
     * The names of a record and of a newer one allow one thing. A number in a picture can go over from a two-wheeler to the car beside
     * it, so a vehicle must be a new one whose boxes fit to a two-wheeler.
     */
    boolean sameSort(Body old, Body b, int v, OwnWay own) {
        if (small(old.kind) == small(b.kind) || old.kind == Kind.VEHICLE_OR_CYCLE || b.kind == Kind.VEHICLE_OR_CYCLE
                || old.kind.group == Kind.Group.THING || b.kind.group == Kind.Group.THING) return true;
        Body little = small(b.kind) ? b : old;
        Body big = little == b ? old : b;
        return misnamed(little.kind, big.kind, big) && misnamed(old, b.spots[v], v, own, b.atMs);
    }

    /** Whether one shape explains this box too, although its place does not fit to that of the record. Only for two vehicles. */
    boolean explains(Body b, Spot s, int v, OwnWay own, long ms) {
        if (b.kind.group != Kind.Group.VEHICLE || s.kind.group != Kind.Group.VEHICLE || small(b.kind) || small(s.kind)) return false;
        looks = 0;
        add(b, b.spots[b.newest()].ms, b, own, b.atMs);
        add(s, v, Math.min(ms, b.atMs), b, own, b.atMs);
        cost = Double.MAX_VALUE;
        fit(b, b, b.provedWide(), b.provedAlong());
        // What this one look takes for long is no proof either.
        boolean shorter = s.form > 1;
        float w = shorter ? Sizes.wide(s.kind) : s.wide();
        float l = shorter ? Sizes.along(s.kind) : s.along();
        if (w != b.provedWide() || l != b.provedAlong()) fit(b, b, w, l);
        if (Sizes.unsure(b.kind) || Sizes.unsure(s.kind)) fitLong(b, b);
        return cost / (3 * looks - 2) <= VEHICLES;
    }

    private void add(Body b, long newest, Body sure, OwnWay own, long at) {
        for (int v = 0; v < b.spots.length; v++) {
            long ms = b.spots[v].ms;
            if (cameras[v] == null || ms == Spot.NEVER || newest - ms > BURST_MS || at - ms > OLDEST_MS) continue;
            add(b.spots[v], v, ms, sure, own, at);
        }
    }

    /** Where the thing was against its place of now when that look was taken, with the speed of the surer record. */
    private void add(Spot s, int v, long ms, Body sure, OwnWay own, long at) {
        if (looks == LOOKS) return;
        double dt = (at - ms) / 1000.0;
        double turn = own.turned(at) - own.turned(ms);
        double c = Math.cos(turn);
        double n = Math.sin(turn);
        double back = sure.y - axle;
        awayX[looks] = c * sure.x + n * back - sure.vx * dt - sure.x;
        awayY[looks] = -n * sure.x + c * back + axle - sure.vy * dt + (sure.ground ? own.way(at) - own.way(ms) : 0) - sure.y;
        unsure[looks] = 0.15 + (0.3 + 0.7 * Math.min(2.5, Math.sqrt(sure.p[15]))) * dt;
        seen[looks] = s;
        view[looks++] = v;
    }

    /** Long only with a proof: looks that were too high for a car, or boxes that end at two different ends. */
    private void fitLong(Body a, Body b) {
        double was = cost;
        cost -= RARE;
        double before = cost;
        fit(a, b, Sizes.wide(Kind.VEHICLE, Sizes.BUS), Sizes.along(Kind.VEHICLE, Sizes.BUS));
        if (cost < before && (a.tall() || b.tall() || twoEnds())) {
            isLong = true;
            cost += RARE;
        } else {
            cost = was;
        }
    }

    /** One look shows its near end and is cut off behind, and another one the other way round. */
    private boolean twoEnds() {
        nearEnd = farEnd = false;
        for (int i = 0; i < looks; i++) {
            Spot s = seen[i];
            int ends = ends(s, view[i], x + awayX[i], y + awayY[i], halfWide, halfLong);
            if (ends == FRONT && (s.cutLeft || s.cutRight)) nearEnd = true;
            if (ends == REAR && (s.cutLeft || s.cutRight)) farEnd = true;
        }
        return nearEnd && farEnd;
    }

    /** The end ahead and the end behind, in the axes of the own car. */
    static final int FRONT = 1, REAR = 2;

    /**
     * Which ends of a thing at that place are seen in this box: its side is not cut off and is where that end should be. The far
     * end of something straight ahead is behind the near one, and nobody can say whether it is seen.
     */
    int ends(Spot s, int v, double px, double py, double w, double l) {
        CameraNumbers c = cameras[v];
        double dx = px - c.x;
        double dy = py - c.y;
        int near = dy > 0 ? REAR : FRONT;
        int all = 0;
        for (int side = 0; side < 2; side++) {
            if (side == 0 ? s.cutLeft : s.cutRight) continue;
            // Of the corners on the left and on the right of the thing, the outermost one.
            double most = Double.NaN;
            double other = 0;
            int end = 0;
            for (int k = 0; k < 2; k++) {
                double rear = turn(v, dx + (k == 0 ? -w : w), dy - l);
                double front = turn(v, dx + (k == 0 ? -w : w), dy + l);
                boolean frontIsOut = side == 0 ? front < rear : front > rear;
                double out = frontIsOut ? front : rear;
                if (!Double.isNaN(most) && (side == 0 ? out >= most : out <= most)) continue;
                most = out;
                other = frontIsOut ? rear : front;
                end = frontIsOut ? FRONT : REAR;
            }
            if (Math.abs(most - (side == 0 ? s.left : s.right)) > SEEN_THERE) continue;
            all |= end == near || Math.abs(most - other) >= TELLS ? end : near;
        }
        return all;
    }

    private double turn(int v, double dx, double dy) {
        return Math.toDegrees(Math.atan2(dx * cos[v] - dy * sin[v], dx * sin[v] + dy * cos[v]));
    }

    /** Moves a shape of this size to where it explains the looks best, in small steps. Keeps the better one. */
    private void fit(Body a, Body b, double w, double l) {
        double oldWide = halfWide;
        double oldLong = halfLong;
        halfWide = w / 2;
        halfLong = l / 2;
        double px = 0, py = 0, c = Double.MAX_VALUE;
        for (int k = 0; k < (a == b ? 1 : 3); k++) {
            double sx = k == 0 ? a.x : k == 1 ? b.x : (a.x + b.x) / 2;
            double sy = k == 0 ? a.y : k == 1 ? b.y : (a.y + b.y) / 2;
            double m = miss(sx, sy, now);
            if (m >= c) continue;
            c = m;
            px = sx;
            py = sy;
        }
        c = miss(px, py, now);
        final double tiny = 1e-3;
        double damp = 0.01;
        for (int i = 0; i < STEPS; i++) {
            miss(px + tiny, py, aside);
            miss(px, py + tiny, ahead);
            double xx = 1e-4, yy = 1e-4, xy = 0, gx = 0, gy = 0;
            for (int k = 0; k < 3 * looks; k++) {
                double ax = (aside[k] - now[k]) / tiny;
                double ay = (ahead[k] - now[k]) / tiny;
                xx += ax * ax;
                yy += ay * ay;
                xy += ax * ay;
                gx += ax * now[k];
                gy += ay * now[k];
            }
            boolean better = false;
            double moved = 0;
            for (int k = 0; k < 4 && !better; k++) {
                double mx = xx + damp;
                double my = yy + damp;
                double all = mx * my - xy * xy;
                double dx = (xy * gy - my * gx) / all;
                double dy = (xy * gx - mx * gy) / all;
                moved = Math.sqrt(dx * dx + dy * dy);
                if (moved > 3) {
                    dx *= 3 / moved;
                    dy *= 3 / moved;
                }
                double m = miss(px + dx, py + dy, aside);
                better = m < c;
                if (better) {
                    px += dx;
                    py += dy;
                    c = m;
                    damp *= 0.3;
                    System.arraycopy(aside, 0, now, 0, 3 * looks);
                } else {
                    damp *= 6;
                }
            }
            if (!better || moved < 0.01) break;
        }
        if (c < cost) {
            cost = c;
            x = px;
            y = py;
        } else {
            halfWide = oldWide;
            halfLong = oldLong;
        }
    }

    /** As in {@link Ground}, for all looks together: the sides and the lower edge that each camera would see of that shape. */
    private double miss(double px, double py, double[] to) {
        double sum = 0;
        for (int i = 0, n = 0; i < looks; i++) {
            int v = view[i];
            CameraNumbers c = cameras[v];
            Spot s = seen[i];
            double dx = px + awayX[i] - c.x;
            double dy = py + awayY[i] - c.y;
            double left = 360, right = -360;
            for (int k = 0; k < 4; k++) {
                double ox = dx + (k < 2 ? -halfWide : halfWide);
                double oy = dy + (k % 2 == 0 ? -halfLong : halfLong);
                double turn = Math.toDegrees(Math.atan2(ox * cos[v] - oy * sin[v], ox * sin[v] + oy * cos[v]));
                left = Math.min(left, turn);
                right = Math.max(right, turn);
            }
            double nx = Math.max(0, Math.abs(dx) - halfWide);
            double ny = Math.max(0, Math.abs(dy) - halfLong);
            double near = Math.max(0.15, Math.sqrt(nx * nx + ny * ny));
            double far = Math.max(1.5, near);
            double place = Math.toDegrees(Math.atan(unsure[i] / far));
            double size = Math.min(Ground.SIZE_MOST, Math.toDegrees(Math.atan(Ground.SIZE_ERROR / far)));
            double more = place * place + size * size;
            boolean goesOn = s.right - s.left > Ground.LONG;
            double atLeft = goesOn ? Ground.LONG_ERROR : s.cutLeft ? Ground.NOTHING : Ground.SIDE_ERROR;
            double atRight = goesOn ? Ground.LONG_ERROR : s.cutRight ? Ground.NOTHING : Ground.SIDE_ERROR;
            double low = Math.max(Ground.LEAST_LOW, s.low);
            double foot = c.height / Math.tan(Math.toRadians(low));
            double atLow = s.low < Ground.LEAST_LOW ? Ground.NOTHING : Ground.LOW_ERROR + Ground.LOW_GROWS * low;
            double deep = foot > unsure[i] + 0.15 ? Math.min(30, Math.toDegrees(Math.atan(c.height / (foot - unsure[i]))) - low) : 30;
            double a = to[n++] = (left - s.left) / Math.sqrt(atLeft * atLeft + more);
            double b = to[n++] = (right - s.right) / Math.sqrt(atRight * atRight + more);
            double d = to[n++] = (Math.toDegrees(Math.atan2(c.height, near)) - s.low) / Math.sqrt(atLow * atLow + deep * deep);
            sum += a * a + b * b + d * d;
        }
        return sum;
    }
}
