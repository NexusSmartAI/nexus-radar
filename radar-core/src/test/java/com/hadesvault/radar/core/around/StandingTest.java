/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.Track;
import com.hadesvault.radar.core.detect.Tracker;
import com.hadesvault.radar.core.source.Place;
import org.junit.Test;

/** While the own car stands, only what the pictures prove to move does move; and that is never told late. */
public class StandingTest {
    private static final float START = 0.4f;
    private static final int STEP = 200;
    private final Around around = Street.around();
    private final Street street = new Street();
    private final AroundThing[] out = new AroundThing[Around.MAX];
    private final Tracker[] trackers = new Tracker[Place.values().length];
    private final float[][] boxes = new float[trackers.length][];

    public StandingTest() {
        for (int i = 0; i < out.length; i++) out[i] = new AroundThing();
        for (int i = 0; i < trackers.length; i++) trackers[i] = new Tracker();
    }

    /** Where a thing is at a moment, in seconds. */
    private interface Way {
        double at(double t);
    }

    /** One look at one thing, with everything that the engine does after it. */
    private void look(Place p, Kind k, double x, double y, long ms) {
        float[] b = Street.box(p, k, x, y);
        int v = p.ordinal();
        boxes[v] = b;
        if (b == null) return;
        street.empty().with(k, 0.8f, b);
        street.look();
        // The boxes of the street are as high as a car, but the detector is sure of its word.
        if (k == Kind.BUS) street.post.kinds[0] = k;
        around.look(p, street.post, START, ms);
        for (int i = 0; i < street.post.count; i++) Street.view(p).toPicture(street.post.found[i]);
        trackers[v].update(street.post, ms, 5000, START);
        around.linked(p, street.post, trackers[v]);
    }

    /** One more picture, in which the box has gone on with the thing. */
    private void follow(Place p, Kind k, double x, double y, long ms) {
        float[] b = Street.box(p, k, x, y);
        int v = p.ordinal();
        if (b == null || boxes[v] == null || trackers[v].count == 0) return;
        Detection from = picture(p, boxes[v]);
        Detection to = picture(p, b);
        Track t = trackers[v].tracks[0];
        t.left += to.left - from.left;
        t.right += to.right - from.right;
        t.top += to.top - from.top;
        t.bottom += to.bottom - from.bottom;
        t.still = Math.abs(to.left - from.left) + Math.abs(to.right - from.right) + Math.abs(to.bottom - from.bottom) < 1e-3;
        boxes[v] = b;
        around.followed(p, trackers[v], ms);
    }

    private static Detection picture(Place p, float[] b) {
        Detection d = new Detection();
        d.set(0, 1, b[0], b[1], b[2], b[3]);
        Street.view(p).toPicture(d);
        return d;
    }

    /** The thing goes its way for so long; a look every second, a picture every 200 ms. */
    private void go(Place p, Kind k, Way x, Way y, long from, long to) {
        for (long ms = from; ms <= to; ms += STEP) {
            if (ms % 1000 == 0) {
                around.speed(0, ms);
                look(p, k, x.at(ms / 1000.0), y.at(ms / 1000.0), ms);
            } else {
                follow(p, k, x.at(ms / 1000.0), y.at(ms / 1000.0), ms);
            }
        }
    }

    private AroundThing only(long now) {
        assertEquals(1, around.read(now, out));
        return out[0];
    }

    private Track measured(Place p, long ms) {
        around.measure(p, trackers[p.ordinal()], ms);
        return trackers[p.ordinal()].tracks[0];
    }

    /** Two cameras never agree about a place. That is no movement. */
    @Test
    public void twoCamerasThatDoNotAgreeMoveNothing() {
        int changes = 0;
        float x = Float.NaN;
        float y = Float.NaN;
        for (int i = 0; i < 20; i++) {
            long ms = i * 300;
            around.speed(0, ms);
            boolean front = i % 2 == 0;
            look(front ? Place.FRONT : Place.RIGHT, Kind.CAR, front ? 2.8 : 3.6, front ? 5.6 : 5, ms);
            AroundThing t = only(ms);
            if (i > 0 && (t.x != x || t.y != y)) changes++;
            x = t.x;
            y = t.y;
            assertTrue(t.calm);
            assertEquals(0, around.bodies[0].vx, 0);
            assertEquals(0, around.bodies[0].vy, 0);
        }
        assertTrue("it changed its place " + changes + " times", changes <= 1);
    }

    /** A box is never at the same place twice, but only one step of three points is no movement yet. */
    @Test
    public void onlyWhatThePictureProvesMoves() {
        around.speed(0, 0);
        look(Place.FRONT, Kind.CAR, 0, 9, 0);
        Track t = trackers[Place.FRONT.ordinal()].tracks[0];
        t.still = false;
        shift(t, 1.5f);
        around.followed(Place.FRONT, trackers[Place.FRONT.ordinal()], 200);
        around.followed(Place.FRONT, trackers[Place.FRONT.ordinal()], 400);
        assertFalse("a point and a half", around.bodies[0].moves);
        shift(t, 1.5f);
        around.followed(Place.FRONT, trackers[Place.FRONT.ordinal()], 600);
        assertFalse("once", around.bodies[0].moves);
        shift(t, 1f);
        around.followed(Place.FRONT, trackers[Place.FRONT.ordinal()], 800);
        Body b = around.bodies[0];
        assertTrue("twice in a row", b.moves);
        assertFalse(b.held);
        assertTrue("to the right with " + b.vx, b.vx > 0.1);
        t.still = true;
        around.followed(Place.FRONT, trackers[Place.FRONT.ordinal()], 1000);
        assertTrue("one still picture is not enough", b.moves);
        around.followed(Place.FRONT, trackers[Place.FRONT.ordinal()], 1200);
        assertFalse("it stands again", b.moves);
        assertEquals(0, b.vx, 0);
        assertEquals(0, b.vy, 0);
    }

    private static void shift(Track t, float points) {
        t.left += points / 320;
        t.right += points / 320;
    }

    /** What comes straight towards the camera hardly leaves its place in the picture. It only gets bigger. */
    @Test
    public void growthIsProofToo() {
        go(Place.FRONT, Kind.CAR, t -> 0, t -> t < 1 ? 10 : 10 - 2 * (t - 1), 0, 2600);
        Body b = around.bodies[0];
        assertTrue(b.moves);
        assertTrue("towards the car with " + b.vy, b.vy < -1);
        assertEquals(6.8, b.y, 0.8);
    }

    @Test
    public void fromOneMetreInASecondEverythingIsFree() {
        look(Place.FRONT, Kind.CAR, 0, 9, 0);
        around.speed(0, 0);
        look(Place.FRONT, Kind.CAR, 0, 9, 300);
        look(Place.FRONT, Kind.CAR, 0, 9, 600);
        assertTrue(around.bodies[0].held);
        around.speed(3.6f, 700);
        around.followed(Place.FRONT, trackers[Place.FRONT.ordinal()], 700);
        Body b = around.bodies[0];
        assertFalse(b.held);
        assertTrue("its speed is open again", b.p[15] > 1);
    }

    /** Whoever was seen to drive goes on when the own car stops. */
    @Test
    public void whatDrivesGoesOnWhenTheOwnCarStops() {
        for (int i = 0; i <= 8; i++) {
            around.speed(20, i * 250);
            look(Place.FRONT, Kind.CAR, 0, 6 + 1.5 * i, i * 250);
        }
        double vy = around.bodies[0].vy;
        assertTrue("" + vy, vy > 8);
        around.speed(0, 2100);
        around.followed(Place.FRONT, new Tracker(), 2100);
        assertTrue(around.bodies[0].moves);
        assertEquals(vy, around.bodies[0].vy, 2);
    }

    /** Across is told by the way over the ground and to which side, not by the form of a box. */
    @Test
    public void whatDrivesAcrossTurnsToItsSide() {
        for (int side = -1; side <= 1; side += 2) {
            around.clear();
            for (int i = 0; i < trackers.length; i++) trackers[i] = new Tracker();
            int s = side;
            go(Place.FRONT, Kind.CAR, t -> s * (-5 + 3.5 * t), t -> 8, 0, 400);
            assertFalse("not at once", around.bodies[0].across);
            go(Place.FRONT, Kind.CAR, t -> s * (-5 + 3.5 * t), t -> 8, 600, 2600);
            AroundThing t = only(2600);
            assertTrue(t.across);
            assertEquals(side * 90, t.heading, 0);
            around.speed(10, 2700);
            around.followed(Place.FRONT, trackers[Place.FRONT.ordinal()], 2700);
            assertFalse("never while the own car drives", only(2700).across);
        }
    }

    /** One camera sees its front part, the other one its side. */
    @Test
    public void aBusBesideInTwoViewsIsOneBus() {
        for (int i = 0; i < 8; i++) {
            around.speed(0, i * 300);
            look(i % 2 == 0 ? Place.RIGHT : Place.FRONT, Kind.BUS, 3.6, 9, i * 300);
        }
        AroundThing t = only(2100);
        assertTrue("so long: " + t.along, t.along > 6);
        assertEquals("both views have seen it", 2, seenBy(around.bodies[0]));
    }

    private static int seenBy(Body b) {
        int n = 0;
        for (int t : b.tracks) if (t != 0) n++;
        return n;
    }

    /** A new record of a moving thing moves too, or it would stand until the next proof. */
    @Test
    public void movementIsHandedOn() {
        go(Place.RIGHT, Kind.CAR, t -> 4.5, t -> 5 - 2.5 * t, 0, 1800);
        assertTrue(around.bodies[0].moves);
        // So far on that no place of the old record fits.
        street.empty().with(Place.RIGHT, Kind.CAR, 9, 1, 0.8f);
        around.look(Place.RIGHT, street.look(), START, 2000);
        for (int i = 0; i < street.post.count; i++) Street.view(Place.RIGHT).toPicture(street.post.found[i]);
        street.post.found[0].track = trackers[Place.RIGHT.ordinal()].tracks[0].id;
        around.linked(Place.RIGHT, street.post, trackers[Place.RIGHT.ordinal()]);
        assertEquals(1, around.count);
        assertTrue(around.bodies[0].moves);
        assertEquals("where it was seen", 9, around.bodies[0].x, 1);
    }

    /** The mean of old looks must not hold back what comes nearer. */
    @Test
    public void aMotorcycleFromBehindIsNotHeldBack() {
        for (Kind k : new Kind[]{Kind.MOTORCYCLE, Kind.CAR}) {
            around.clear();
            for (int i = 0; i < trackers.length; i++) trackers[i] = new Tracker();
            go(Place.REAR, k, t -> 0.2, t -> -22 + 5 * t, 0, 2400);
            Track t = measured(Place.REAR, 2400);
            assertEquals(k + ": metres between them", 22 - 12 - 2.1 - Sizes.along(k) / 2, t.gap, 1.5);
            assertTrue(k + " touches in " + t.reach, t.reach < 3);
            assertTrue(t.brake > 0);
            assertTrue(t.inWay);
        }
    }

    /** No picture shows that it rolls, only its place in one look after the other. */
    @Test
    public void whatRollsSlowlyIsNotLeftBehind() {
        around.speed(0, 0);
        for (int i = 0; i <= 12; i++) {
            around.speed(0, i * 1000);
            look(Place.REAR, Kind.CAR, 0, -10 + 0.45 * i, i * 1000);
        }
        assertEquals(-4.6, only(12_000).y, 0.7);
    }

    /** Before anybody knows how fast it is, it must not look as if it did not come. */
    @Test
    public void rightAfterTheProofItsSpeedIsNotKnown() {
        go(Place.REAR, Kind.PERSON, t -> 0.3, t -> t < 1 ? -9 : -9 + 1.5 * (t - 1), 0, 1000);
        assertEquals("it stands", Float.POSITIVE_INFINITY, measured(Place.REAR, 1000).reach, 0);
        Body b = around.bodies[0];
        b.go();
        Track t = measured(Place.REAR, 1000);
        assertFalse(Float.isNaN(t.gap));
        assertTrue(Float.isNaN(t.reach));
    }

    @Test
    public void whatNobodySeesAnyMoreHasNoGap() {
        go(Place.FRONT, Kind.CAR, t -> 0, t -> 8, 0, 1000);
        assertEquals(8 - 2.1 - 2.1, measured(Place.FRONT, 1000).gap, 0.8);
        assertTrue(measured(Place.FRONT, 1000).inWay);
        assertTrue("not seen for so long", Float.isNaN(measured(Place.FRONT, 1900).gap));
        around.speed(0, 1200);
        around.look(Place.FRONT, street.empty().look(), START, 1200);
        assertTrue("the last look did not find it", Float.isNaN(measured(Place.FRONT, 1200).gap));
    }

    /** GPS says 1 to 4 km/h while the car stands, and once in a while much more. */
    @Test
    public void picturesThatStandCountMoreThanOneWildAnswer() {
        around.speed(0, 0);
        around.still(true, 100);
        around.gps(3, false, Float.NaN, 200, 200);
        look(Place.FRONT, Kind.CAR, 0, 9, 200);
        assertTrue("3 km/h", around.bodies[0].held);
        around.gps(12, false, Float.NaN, 1200, 1200);
        look(Place.FRONT, Kind.CAR, 0, 9, 1200);
        assertTrue("one wild answer", around.bodies[0].held);
        around.gps(12, false, Float.NaN, 1300, 1300);
        look(Place.FRONT, Kind.CAR, 0, 9, 1300);
        assertFalse("two in a row", around.bodies[0].held);
    }

    @Test
    public void picturesDoNotMakeASpeedThatNobodyKnows() {
        around.still(true, 100);
        around.speed(Float.NaN, 200);
        assertFalse(around.stands(200));
    }

    /** Something that leaves one view should be seen in the next one. */
    @Test
    public void whatHasPassedIsExpectedBeside() {
        around.speed(30, 0);
        for (int i = 0; i <= 13; i++) {
            around.speed(30, i * 200);
            look(Place.FRONT, Kind.MOTORCYCLE, 3, 8 - 0.6 * i, i * 200);
        }
        long seen = around.bodies[0].seenMs;
        assertFalse("seen just now", around.expected(Place.RIGHT, seen + 300));
        boolean right = false;
        for (int ms = 500; ms <= 1500; ms += 100) {
            right |= around.expected(Place.RIGHT, seen + ms);
            assertFalse("not on that side", around.expected(Place.LEFT, seen + ms));
        }
        assertTrue(right);
    }

    /** While reversing: the side that somebody comes from. */
    @Test
    public void theSideFromWhichSomethingComes() {
        assertNull(around.side(0));
        go(Place.REAR, Kind.CAR, t -> 6 - 1.5 * t, t -> -6, 0, 1800);
        assertSame(Place.RIGHT, around.side(1800));
        assertSame("kept for a while", Place.RIGHT, around.side(4000));
        assertNull(around.side(9000));
    }
}
