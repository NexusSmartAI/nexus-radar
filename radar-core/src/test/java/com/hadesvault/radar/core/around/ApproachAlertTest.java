/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.StallWatch;
import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.PostProcess;
import com.hadesvault.radar.core.detect.Track;
import com.hadesvault.radar.core.detect.Tracker;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.feature.Feature;
import com.hadesvault.radar.core.feature.FeatureId;
import com.hadesvault.radar.core.feature.Features;
import com.hadesvault.radar.core.feature.Hints;
import com.hadesvault.radar.core.feature.Motion;
import com.hadesvault.radar.core.feature.Sight;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.core.source.SourceState;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * No recorded drive has a near miss in it, so these are made up: something really comes, the boxes shake as those of a detector
 * do, and the alert with places in metres is compared with the one from the picture alone. It may never come later than one picture.
 */
public class ApproachAlertTest {
    /** Usual sides and height of the things, in metres. */
    private enum Thing {
        CAR(1.7, 4.2, 1.5, Kind.CAR), MOTORCYCLE(0.8, 2, 1.6, Kind.MOTORCYCLE), PERSON(0.5, 0.5, 1.7, Kind.PERSON);

        final double wide, along, high;
        final Kind kind;

        Thing(double wide, double along, double high, Kind kind) {
            this.wide = wide;
            this.along = along;
            this.high = high;
            this.kind = kind;
        }
    }

    /** Where the metres come from. */
    private enum Metres {
        /** The true gap, but the thing seems to stand: its speed is held at nothing, or its error is as big as the speed. */
        STUCK,
        /** What the places of the app say, with the pictures telling them that the own car stands. */
        PLACES
    }

    private static final long PICTURE = 250;
    private static final double HALF_LONG = 2.1, HALF_WIDE = 0.85;

    @Test
    public void aMotorcycleFromBehind() {
        for (double x : new double[]{0, 1.3, -1.3}) {
            for (float own : new float[]{0, 10}) compare(Thing.MOTORCYCLE, Place.REAR, x, -25, 0, 5 - own / 3.6, own);
        }
    }

    @Test
    public void aCarRollsTowardsTheFront() {
        for (double x : new double[]{0, 0.8}) {
            for (float own : new float[]{0, 10}) compare(Thing.CAR, Place.FRONT, x, 12, 0, -1 - own / 3.6, own);
        }
    }

    @Test
    public void aCarRollsTowardsTheRear() {
        compare(Thing.CAR, Place.REAR, 0, -12, 0, 1, 0);
    }

    @Test
    public void aPersonStepsInFromTheSide() {
        for (int side = -1; side <= 1; side += 2) {
            compare(Thing.PERSON, Place.FRONT, side * 4, 4, -side * 1.4, 0, 0);
            compare(Thing.PERSON, Place.FRONT, side * 4, 10.5, -side * 1.4, -10 / 3.6, 10);
            compare(Thing.PERSON, Place.FRONT, side * 2, 6, -side * 1.4, -10 / 3.6, 10);
        }
    }

    /** Something hid it, or it comes in from the side: the first look at it is a close one, and it is called a vehicle. */
    @Test
    public void whatIsSeenLateHasItsAlertAtTheFirstLook() {
        List<String> wrong = new ArrayList<>();
        for (double seen : new double[]{8, 6, 5, 4}) {
            for (long every : new long[]{250, 1000, 1200}) {
                late(wrong, Thing.MOTORCYCLE, Place.REAR, 0, -25, 0, 5 - 10 / 3.6, seen, every);
                late(wrong, Thing.MOTORCYCLE, Place.REAR, 1.3, -25, 0, 5 - 10 / 3.6, seen, every);
                late(wrong, Thing.MOTORCYCLE, Place.FRONT, 0.5, 30, 0, -6, seen, every);
                late(wrong, Thing.MOTORCYCLE, Place.LEFT, -8, 0.5, 2, 0, seen, every);
                late(wrong, Thing.MOTORCYCLE, Place.LEFT, -3, -1, 0.7, 0.2, seen, every);
                late(wrong, Thing.PERSON, Place.FRONT, 3, 8, -1, -10 / 3.6, seen, every);
                late(wrong, Thing.CAR, Place.FRONT, 3.5, 8, -1.2, -1, seen, every);
            }
        }
        // Two of 5040 runs: a crossing motorcycle and a car that cuts in, whose shaking box is wide or small at one look.
        assertTrue(wrong.size() + "\n" + wrong, wrong.size() <= 2);
    }

    private static void late(List<String> wrong, Thing thing, Place place, double x, double y, double vx, double vy, double seen, long every) {
        Kind named = thing == Thing.CAR ? Kind.CAR : Kind.VEHICLE;
        for (int seed = 0; seed < 60; seed++) {
            long[] at = run(thing, named, place, x, y, vx, vy, 10, Metres.PLACES, every, seed, seen);
            if (at[0] < 0 || at[1] >= 0 && at[1] <= at[0] + PICTURE) continue;
            wrong.add(thing + " at " + place + " x " + x + " seen from " + seen + " m every " + every + " ms, " + seed + ": " + at[1] + " instead of " + at[0] + "\n");
        }
    }

    /** Each one also as what the detector often says for it, and with looks as often and as seldom as the player gives them. */
    private static void compare(Thing thing, Place place, double x, double y, double vx, double vy, float own) {
        List<String> wrong = new ArrayList<>();
        int alerts = 0;
        int runs = 0;
        for (Kind named : new Kind[]{thing.kind, Kind.VEHICLE}) {
            for (Metres metres : Metres.values()) {
                for (long every : new long[]{250, 500, 1000, 1500}) {
                    for (int seed = 0; seed < 12; seed++) {
                        long[] at = run(thing, named, place, x, y, vx, vy, own, metres, every, seed, 99);
                        String who = thing + " named " + named + " at " + place + " x " + x + " own " + own + " " + metres + " every " + every + " ms, " + seed;
                        runs++;
                        if (at[0] < 0) continue;
                        alerts++;
                        if (at[1] < 0 || at[1] > at[0] + PICTURE) wrong.add(who + ": begins at " + at[1] + " instead of " + at[0] + " ms\n");
                        else if (at[3] < at[2] - PICTURE) wrong.add(who + ": ends at " + at[3] + " instead of " + at[2] + " ms\n");
                    }
                }
            }
        }
        assertTrue(wrong.size() + " of " + alerts + "\n" + wrong, wrong.isEmpty());
        assertTrue("the test shows something: " + alerts + " of " + runs, alerts > runs / 4);
    }

    /**
     * @param seen the camera sees it only when it is so near, in metres
     * @return when a warning begins from the picture alone, and with metres; and the last look with one for both. -1 for never
     */
    private static long[] run(Thing thing, Kind named, Place place, double x0, double y0, double vx, double vy, float own, Metres metres,
            long every, int seed, double seen) {
        Random r = new Random(seed);
        Around around = Street.around();
        Tracker tracker = new Tracker();
        Street street = new Street();
        Feature before = close();
        Feature after = close();
        long[] out = {-1, -1, -1, -1};
        long phase = r.nextInt((int) every);
        for (long t = 0; t < 20_000; t += 50) {
            long ms = 1_000_000 + t;
            if (t % 1000 == 0) around.speed(own, ms);
            if (own == 0) around.still(true, ms);
            if ((t + phase) / every == (t + phase - 50) / every && t > 0) continue;
            double x = x0 + vx * t / 1000;
            double y = y0 + vy * t / 1000;
            double gapX = Math.max(0, Math.abs(x) - HALF_WIDE - thing.wide / 2);
            double gapY = Math.max(0, Math.abs(y) - HALF_LONG - thing.along / 2);
            double gap = Math.hypot(gapX, gapY);
            // It touches, has gone past, or has crossed.
            if (gap < 0.1 || y0 > 0 != y > 0 || vx * x > 0 && gapX > 0) break;
            street.empty();
            float[] b = box(place, thing, x, y);
            if (b != null && gap <= seen) {
                float w = b[2] - b[0];
                float h = b[3] - b[1];
                for (int i = 0; i < 4; i++) b[i] = (float) Math.max(0, Math.min(1, b[i] + r.nextGaussian() * 0.015 * (i % 2 == 0 ? w : h)));
                street.with(named, 0.8f, b);
            }
            PostProcess post = street.look();
            around.look(place, post, 0.4f, ms);
            for (int i = 0; i < post.count; i++) Street.view(place).toPicture(post.found[i]);
            tracker.update(post, ms, Math.max(1500, every * 3 / 2), 0.4f);
            around.linked(place, post, tracker);
            around.followed(place, tracker, ms);
            around.measure(place, tracker, ms);
            AlertLevel old = look(before, place, tracker, ms, own, every, true);
            for (int i = 0; metres == Metres.STUCK && i < tracker.count; i++) {
                Track k = tracker.tracks[i];
                k.gap = k.matched ? (float) gap : Float.NaN;
                k.reach = Float.POSITIVE_INFINITY;
                k.brake = 0;
                k.inWay = Math.abs(x) < HALF_WIDE + thing.wide / 2;
            }
            AlertLevel now = look(after, place, tracker, ms, own, every, false);
            if (old.compareTo(AlertLevel.WARNING) >= 0) {
                if (out[0] < 0) out[0] = t;
                out[2] = t;
            }
            if (now.compareTo(AlertLevel.WARNING) >= 0) {
                if (out[1] < 0) out[1] = t;
                out[3] = t;
            }
        }
        return out;
    }

    private static Feature close() {
        for (Feature f : Features.create()) if (f.id() == FeatureId.CLOSE_OBJECTS) return f;
        throw new AssertionError();
    }

    /** @param picture as for a camera without places in metres */
    private static AlertLevel look(Feature f, Place place, Tracker tracker, long ms, float own, long every, boolean picture) {
        Sight s = new Sight();
        s.source = SourceConfig.recorder(place);
        s.source.laid = picture;
        s.state = SourceState.RUNNING;
        s.flow = StallWatch.State.RUNNING;
        s.motion = new Motion(own, Motion.Choice.NONE);
        s.now = ms;
        s.keepMs = Math.max(1500, every * 3 / 2);
        s.objects = tracker;
        AlertLevel[] most = {AlertLevel.NONE};
        Hints hints = (level, kind, id) -> {
            if (level.compareTo(most[0]) > 0) most[0] = level;
        };
        f.look(s, hints);
        return most[0];
    }

    /** With its true height, so that it grows in the picture as a real thing does. Null when the camera does not see it. */
    private static float[] box(Place p, Thing thing, double x, double y) {
        CameraNumbers c = Street.CAR.of(p);
        Ground g = Street.ground(p);
        double turn = Math.toRadians(c.turn);
        double left = 90, right = -90, near = 1000, far = 0;
        for (int i = 0; i <= 4; i++) {
            for (int k = 0; k <= 4; k++) {
                double dx = x - c.x + thing.wide * (i / 4.0 - 0.5);
                double dy = y - c.y + thing.along * (k / 4.0 - 0.5);
                double ahead = dx * Math.sin(turn) + dy * Math.cos(turn);
                if (ahead <= 0.05) continue;
                double a = Math.toDegrees(Math.atan2(dx * Math.cos(turn) - dy * Math.sin(turn), ahead));
                left = Math.min(left, a);
                right = Math.max(right, a);
                near = Math.min(near, Math.hypot(dx, dy));
                far = Math.max(far, Math.hypot(dx, dy));
            }
        }
        if (left >= right) return null;
        boolean mirror = p == Place.REAR;
        double a = column(g, mirror ? right : left, mirror);
        double b = column(g, mirror ? left : right, mirror);
        if (b - a < 0.005) return null;
        double middle = (a + b) / 2;
        double low = row(g, middle, Math.toDegrees(Math.atan2(c.height, near)));
        // What is higher than the camera reaches up most where it is nearest.
        double top = row(g, middle, Math.toDegrees(Math.atan2(c.height - thing.high, thing.high > c.height ? near : far)));
        return low - top < 0.01 ? null : new float[]{(float) a, (float) top, (float) b, (float) low};
    }

    private static double column(Ground g, double turn, boolean mirror) {
        double[] at = new double[2];
        double from = 0, to = 1;
        for (int i = 0; i < 30; i++) {
            double m = (from + to) / 2;
            g.look(m, 0.5, at);
            if (at[0] < turn != mirror) from = m;
            else to = m;
        }
        return from;
    }

    private static double row(Ground g, double column, double low) {
        double[] at = new double[2];
        double from = 0, to = 1;
        for (int i = 0; i < 30; i++) {
            double m = (from + to) / 2;
            g.look(column, m, at);
            if (at[1] < low) from = m;
            else to = m;
        }
        return from;
    }
}
