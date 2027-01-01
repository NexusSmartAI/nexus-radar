/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.LensShape;
import com.hadesvault.radar.core.detect.PostProcess;
import com.hadesvault.radar.core.detect.PostProcessTest;
import com.hadesvault.radar.core.detect.Track;
import com.hadesvault.radar.core.detect.Tracker;
import com.hadesvault.radar.core.detect.WideView;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import org.junit.Test;

import java.util.Random;

public class AroundTest {
    private static final float START = 0.4f;
    private final Around around = Street.around();
    private final Street street = new Street();
    private final AroundThing[] out = new AroundThing[Around.MAX];

    public AroundTest() {
        for (int i = 0; i < out.length; i++) out[i] = new AroundThing();
    }

    private void look(Place p, long ms) {
        around.look(p, street.look(), START, ms);
    }

    private AroundThing only(long now) {
        assertEquals(1, around.read(now, out));
        return out[0];
    }

    private void see(Place p, Kind k, double x, double y, long ms) {
        street.empty().with(p, k, x, y, 0.8f);
        look(p, ms);
    }

    /** It comes towards us on the right, first seen in front, then beside, then behind. */
    @Test
    public void oneThingKeepsItsNumberAroundTheCar() {
        around.speed(36, 0);
        int id = 0;
        int views = 0;
        double y = 14;
        for (long ms = 0; y > -14; ms += 100, y -= 1.8) {
            if (ms % 1000 == 0) around.speed(36, ms);
            Place p = Street.PLACES[new int[]{0, 3, 1}[(int) (ms / 100 % 3)]];
            if (Street.box(p, Kind.CAR, 3.4, y) != null) {
                see(p, Kind.CAR, 3.4, y, ms);
                views |= 1 << p.ordinal();
            }
            int n = around.read(ms, out);
            assertTrue("no double at " + y, n <= 1);
            if (n == 0) continue;
            if (id == 0) id = out[0].id;
            assertEquals("at " + y, id, out[0].id);
            assertEquals(3.4, out[0].x, 0.7);
            assertNotEquals("at " + y, Lane.OWN, out[0].lane);
            if (y < 9 && y > -9) assertEquals(Lane.RIGHT, out[0].lane);
            if (y < 6) assertEquals(Way.ONCOMING, out[0].way);
        }
        assertEquals("front, right and rear", 3, Integer.bitCount(views));
        assertEquals(180, Math.abs(out[0].heading), 15);
    }

    @Test
    public void twoCamerasSeeOneThing() {
        see(Place.FRONT, Kind.CAR, 4, 7, 1000);
        see(Place.RIGHT, Kind.CAR, 4, 7, 1000);
        AroundThing t = only(1000);
        assertEquals(4, t.x, 0.4);
        assertEquals(7, t.y, 0.5);
        assertTrue(t.exact && t.confirmed);
    }

    @Test
    public void twoThingsStayTwo() {
        for (int i = 0; i < 5; i++) {
            street.empty().with(Place.FRONT, Kind.CAR, 0, 7, 0.8f).with(Place.FRONT, Kind.CAR, 3.4, 7, 0.8f)
                    .with(Place.FRONT, Kind.MOTORCYCLE, -2.2, 7, 0.8f);
            look(Place.FRONT, i * 300);
        }
        assertEquals(3, around.read(1200, out));
    }

    /** The one ahead drives as fast as we do. */
    @Test
    public void theCarAheadStaysAheadInTheOwnLane() {
        for (int i = 0; i < 8; i++) {
            around.speed(36, i * 500);
            see(Place.FRONT, Kind.CAR, 0, 8, i * 500);
        }
        AroundThing t = only(4300);
        assertEquals(Lane.OWN, t.lane);
        assertTrue(t.ownPossible);
        assertEquals(Way.SAME, t.way);
        assertEquals("carried on for 0.8 s without a look", 8, t.y, 1.2);
        assertEquals(0, t.heading, 10);
    }

    /** What stands comes nearer as fast as we drive, also at the first look. */
    @Test
    public void theOwnWayIsTakenOff() {
        around.speed(36, 0);
        see(Place.LEFT, Kind.PERSON, -3, 4, 0);
        assertEquals(4 - 5, only(500).y, 0.4);
    }

    @Test
    public void inATurnTheWorldTurnsTheOtherWay() {
        around.speed(18, 0);
        around.turn(20, 0);
        see(Place.FRONT, Kind.PERSON, 0, 8, 0);
        see(Place.FRONT, Kind.PERSON, 0, 8, 0);
        AroundThing t = only(1000);
        assertTrue("to the left: " + t.x, t.x < -0.8);
    }

    @Test
    public void nothingIsCarriedOnForLong() {
        see(Place.FRONT, Kind.CAR, 0, 8, 0);
        see(Place.FRONT, Kind.CAR, 0, 8, 300);
        see(Place.FRONT, Kind.CAR, 0, 8, 600);
        street.empty();
        look(Place.FRONT, 1200);
        AroundThing t = only(1500);
        assertSame(AroundThing.State.CARRIED, t.state);
        assertEquals(900, t.ageMs);
        assertEquals(1, around.read(600 + Around.CARRY_MS, out));
        assertEquals(0, around.read(601 + Around.CARRY_MS, out));
    }

    /** Real things are never left out because their place is not clear. */
    @Test
    public void whatHasNoGoodPlaceIsStillThere() {
        street.empty().with(Kind.CAR, 0.8f, 0.3f, 0.02f, 0.32f, 0.9f).with(Kind.PERSON, 0.8f, 0.7f, 0.1f, 0.72f, 0.38f);
        look(Place.FRONT, 0);
        assertEquals(2, around.read(0, out));
        for (int i = 0; i < 2; i++) {
            assertFalse(out[i].exact);
            assertFalse(Float.isNaN(out[i].x + out[i].y));
        }
    }

    @Test
    public void fartherThanTenMetresNothingIsExact() {
        for (int i = 0; i < 6; i++) see(Place.FRONT, Kind.CAR, 0, 13, i * 200);
        assertFalse(only(1000).exact);
    }

    @Test
    public void worksWithoutASpeed() {
        double y = 9;
        for (long ms = 0; ms <= 1500; ms += 300, y -= 1.5) see(ms % 600 == 0 ? Place.FRONT : Place.RIGHT, Kind.CAR, 3.4, y, ms);
        AroundThing t = only(1700);
        assertEquals(Lane.RIGHT, t.lane);
        assertEquals(Way.UNKNOWN, t.way);
        assertTrue(Float.isNaN(t.heading));
        assertEquals("goes on with the speed against us", y + 0.5, t.y, 1);
    }

    /** GPS comes and goes; what is known about a thing does not jump. */
    @Test
    public void theSpeedMayComeAndGo() {
        for (int i = 0; i < 20; i++) {
            around.speed(i % 8 < 4 ? 36 : Float.NaN, i * 300);
            see(Place.FRONT, Kind.CAR, 0, 8, i * 300);
            if (i > 3) assertEquals(8, only(i * 300 + 300).y, 1);
        }
    }

    @Test
    public void aRiderAndHisBikeAreOne() {
        see(Place.FRONT, Kind.MOTORCYCLE, 2.5, 6, 0);
        see(Place.RIGHT, Kind.PERSON, 2.5, 6, 0);
        assertEquals(1, around.read(0, out));
        assertEquals(Kind.MOTORCYCLE, out[0].kind);
    }

    @Test
    public void aWeakAnswerBeginsNothing() {
        street.empty().with(Place.FRONT, Kind.CAR, 0, 8, 0.3f);
        look(Place.FRONT, 0);
        assertEquals(0, around.read(0, out));
        see(Place.FRONT, Kind.CAR, 0, 8, 300);
        street.empty().with(Place.FRONT, Kind.CAR, 0, 8, 0.3f);
        look(Place.FRONT, 900);
        assertEquals("but it confirms what is known", 0, only(900).ageMs);
    }

    @Test
    public void signsDoNotStandOnTheRoad() {
        street.empty().with(Kind.TRAFFIC_LIGHT, 0.9f, 0.4f, 0.1f, 0.45f, 0.3f);
        look(Place.FRONT, 0);
        assertEquals(0, around.read(0, out));
    }

    @Test
    public void nothingStandsInsideTheOwnCar() {
        for (double y = 6; y > 3.6; y -= 0.4) see(Place.FRONT, Kind.MOTORCYCLE, 0, y, (long) ((6 - y) * 500));
        AroundThing t = only(2300);
        assertTrue(t.x + " " + t.y, Math.abs(t.x) >= 1.19 || Math.abs(t.y) >= 3.09);
    }

    /** What the boxes of the picture follow stays alive and moves on. */
    @Test
    public void aFollowedPictureKeepsAThing() {
        Tracker tracker = new Tracker();
        around.speed(0, 0);
        link(tracker, 4, 3, 0);
        double y = 3;
        for (long ms = 200; ms <= 2400; ms += 200) {
            around.speed(0, ms);
            float[] a = Street.box(Place.RIGHT, Kind.CAR, 4, y);
            y -= 0.2;
            shift(tracker, a, Street.box(Place.RIGHT, Kind.CAR, 4, y));
            around.followed(Place.RIGHT, tracker, ms);
        }
        AroundThing t = only(2400);
        assertEquals(0, t.ageMs);
        assertEquals(4, t.x, 0.8);
        assertEquals(y, t.y, 0.9);
        assertSame(AroundThing.State.SEEN, t.state);
        tracker.tracks[0].lost = true;
        around.followed(Place.RIGHT, tracker, 2600);
        assertSame(AroundThing.State.CARRIED, only(2600).state);
        assertEquals(0, around.read(2401 + Around.LOST_MS, out));
    }

    /** A calm view waits longer for its next look than a place is carried on. Its box is still on the picture, so it is still a thing. */
    @Test
    public void aThingStaysAsLongAsItsMark() {
        Tracker tracker = new Tracker();
        // In a driving car a box that does not move proves nothing.
        around.speed(20, 0);
        link(tracker, 4, 3, 0);
        for (long ms = 200; ms <= 6000; ms += 200) {
            around.speed(20, ms);
            around.followed(Place.RIGHT, tracker, ms);
            int n = around.read(ms, out);
            if (ms <= 4800) {
                assertEquals("at " + ms, 1, n);
                assertTrue(out[0].marked(Place.RIGHT, tracker.tracks[0].id));
            }
            if (ms > Around.CARRY_MS + 200 && n == 1) assertFalse("an old place is rough", out[0].exact);
        }
        assertEquals("but not for ever", 0, around.read(6000, out));
    }

    @Test
    public void withoutItsMarkAThingIsGoneAsBefore() {
        Tracker tracker = new Tracker();
        around.speed(0, 0);
        link(tracker, 4, 3, 0);
        assertEquals(1, around.read(Around.CARRY_MS, out));
        assertEquals(0, around.read(Around.CARRY_MS + 1, out));
    }

    /** Its lower edge hangs above the road, so the place of that edge is farther out than the side of the bus. */
    @Test
    public void theTailOfABusIsNearerThanItsLowerEdgeSays() {
        for (Place p : new Place[]{Place.LEFT, Place.RIGHT}) {
            // Over the upper edge of the strip, and where its lower edge would stand it would be as high as a bus.
            float[] tail = p == Place.LEFT ? new float[]{0.27f, 0, 0.88f, 0.73f} : new float[]{0.17f, 0, 0.97f, 0.76f};
            Track t = measured(p, Kind.VEHICLE, tail);
            assertTrue(p + " gap " + t.gap, t.gap > 0.5 && t.gap < 1.5);
            assertTrue("nobody knows how it moves: " + t.reach, Float.isNaN(t.reach));
        }
    }

    /** All others keep the gap of their place: cars, what is cut off but not high, a bus two lanes away, and a three-wheeler. */
    @Test
    public void onlyTheSideOfABusIsMeasuredLikeThat() {
        float[] car = Street.part(Place.LEFT, 1.7, 4.2, 1.5, -3.1, 0.5);
        assertEquals(1.2, measured(Place.LEFT, Kind.VEHICLE, car).gap, 0.35);
        assertFalse(Float.isNaN(measured(Place.LEFT, Kind.VEHICLE, car).reach));
        float[] near = {0.2f, 0, 0.8f, 0.95f};
        assertFalse(Float.isNaN(measured(Place.LEFT, Kind.CAR, near).reach));
        float[] far = {0.16f, 0, 0.75f, 0.53f};
        Track t = measured(Place.LEFT, Kind.BUS, far);
        assertTrue("gap " + t.gap, t.gap > 2);
        assertFalse(Float.isNaN(t.reach));
        float[] tail = {0.27f, 0, 0.88f, 0.73f};
        assertFalse(Tall.nearest(Place.LEFT, PostProcessTest.d(0, 0.9f, tail[0], tail[1], tail[2], tail[3]), Kind.THREE_WHEELER, 20, 1.1) > 0);
        assertFalse(Tall.nearest(Place.FRONT, PostProcessTest.d(0, 0.9f, tail[0], tail[1], tail[2], tail[3]), Kind.BUS, 20, 0.7) > 0);
    }

    /** What the strip cuts off above is at least as high as what is seen of it, so it proves a bus too. Never a car right beside us. */
    @Test
    public void whatGoesOnOverASideViewAndIsHigherThanACarIsABus() {
        assertTrue(tall(Place.LEFT, Kind.VEHICLE, 0.27f, 0, 0.88f, 0.73f));
        assertTrue(tall(Place.RIGHT, Kind.VEHICLE, 0.17f, 0, 0.97f, 0.76f));
        assertFalse("a car that fills the view", tall(Place.LEFT, Kind.VEHICLE, 0.1f, 0, 0.9f, 0.95f));
        assertFalse("too narrow", tall(Place.LEFT, Kind.VEHICLE, 0.5f, 0, 0.6f, 0.73f));
        assertFalse(tall(Place.LEFT, Kind.THREE_WHEELER, 0.27f, 0, 0.88f, 0.73f));
        assertFalse("only beside the car", tall(Place.REAR, Kind.VEHICLE, 0.27f, 0, 0.88f, 0.73f));
    }

    private static boolean tall(Place p, Kind k, float left, float top, float right, float bottom) {
        return Tall.bus(p, PostProcessTest.d(0, 0.9f, left, top, right, bottom), k);
    }

    /** What the alerts get to know about this box after three looks. */
    private Track measured(Place p, Kind k, float[] box) {
        around.clear();
        Tracker tracker = new Tracker();
        long from = begin += 100_000;
        for (long ms = from; ms <= from + 1400; ms += 700) {
            around.speed(12, ms);
            street.empty().with(k, 0.8f, box);
            look(p, ms);
            toPicture(p);
            tracker.update(street.post, ms, 5000, START);
            around.linked(p, street.post, tracker);
            around.measure(p, tracker, ms);
        }
        assertFalse(p + " has a place", Float.isNaN(tracker.tracks[0].gap));
        return tracker.tracks[0];
    }

    private void link(Tracker tracker, double x, double y, long ms) {
        link(Place.RIGHT, tracker, x, y, ms);
    }

    private void link(Place p, Tracker tracker, double x, double y, long ms) {
        see(p, Kind.CAR, x, y, ms);
        toPicture(p);
        tracker.update(street.post, ms, 700, START);
        around.linked(p, street.post, tracker);
    }

    /** Its box stands still in the picture. That is no reason to let it slide past us, or to begin a new one at each look. */
    @Test
    public void whatDrivesAsFastAsWeKeepsItsPlace() {
        for (int kmh : new int[]{20, 40, 50, 60, 80}) {
            for (int each : new int[]{700, 900, 1200, 1600}) keepsPace(Place.FRONT, kmh, each, 0, 9, true);
            for (int each : new int[]{1500, 2200, 3000}) keepsPace(Place.REAR, kmh, each, 0, -9, true);
        }
    }

    /** Also when the picture is too dark to say whether the box has moved. */
    @Test
    public void inTheDarkItKeepsItsSideToo() {
        for (int kmh : new int[]{40, 60, 80}) {
            keepsPace(Place.FRONT, kmh, 1200, 0, 9, false);
            keepsPace(Place.REAR, kmh, 2200, 0, -9, false);
        }
    }

    private void keepsPace(Place p, int kmh, int each, double x, double y, boolean clear) {
        String what = p + " " + kmh + " km/h, looks each " + each;
        around.clear();
        Tracker tracker = new Tracker();
        long from = begin += 100_000;
        int id = 0;
        double worst = 0;
        for (long ms = from; ms < from + 20_000; ms += 100) {
            if ((ms - from) % 1000 == 0) around.speed(kmh, ms);
            if ((ms - from) % each == 0) {
                see(p, Kind.CAR, x, y, ms);
                toPicture(p);
                tracker.update(street.post, ms, 5000, START);
                around.linked(p, street.post, tracker);
            } else if (ms % 200 == 0) {
                tracker.tracks[0].still = clear;
                around.followed(p, tracker, ms);
            } else continue;
            // A drawing is so much later than the newest picture.
            assertEquals(what + " at " + (ms - from), 1, around.read(ms + 300, out));
            if (id == 0) id = out[0].id;
            assertEquals(what, id, out[0].id);
            assertTrue(what + ": " + out[0].y, out[0].y > 0 == y > 0);
            if (ms > from) worst = Math.max(worst, Math.abs(out[0].y - y));
        }
        assertTrue(what + ": " + worst, worst < (clear ? 4 : 6));
    }

    private long begin;

    /** One look, and then only the calculation: what is before us in our way stays before us. */
    @Test
    public void nothingIsCalculatedThroughTheOwnCar() {
        for (int side = -1; side <= 1; side += 2) {
            around.clear();
            long ms = begin += 100_000;
            around.speed(side * 60, ms);
            see(side > 0 ? Place.FRONT : Place.REAR, Kind.CAR, 0, side * 7, ms);
            for (int late = 0; late <= 1500; late += 100) assertTrue(side + " after " + late, only(ms + late).y * side > 2);
        }
    }

    /** Another record has taken over its box. Then nothing shows any more that it is still there. */
    @Test
    public void aThingThatLostItsMarkEndsSoon() {
        Tracker tracker = new Tracker();
        around.speed(0, 0);
        link(tracker, 4.5, 0, 0);
        int id = tracker.tracks[0].id;
        for (int i = 1; i <= 4; i++) {
            see(Place.RIGHT, Kind.CAR, 9, 8, i * 700);
            toPicture(Place.RIGHT);
            tracker.tracks[0].id = street.post.found[0].track = id;
            around.linked(Place.RIGHT, street.post, tracker);
            for (int ms = 0; ms <= 600; ms += 200) around.followed(Place.RIGHT, tracker, i * 700 + ms);
            if (i == 1) assertEquals(2, around.read(700, out));
        }
        assertEquals("the one that is not there", 9, only(700 + 1600).x, 1);
    }

    /** The place of a box can jump by metres. When its tracker says that it is still the same thing, it is one. */
    @Test
    public void whatOneCameraFollowedIsOneThing() {
        assertEquals(1, afterAJump(9, 1));
        assertEquals("with the number that it had", 1, out[0].id);
        assertEquals("at the place that was seen last", 9, around.bodies[0].x, 1);
        assertEquals("its figure does not jump", 4.5, out[0].x, 0.3);
        assertEquals(1, around.read(300 + 1400, out));
        assertEquals("but is there soon", 9, out[0].x, 1);
    }

    /** A tracker can change over to another thing. Then both stay. */
    @Test
    public void inAnotherDirectionItIsAnotherThing() {
        assertEquals(2, afterAJump(9, 8));
    }

    private int afterAJump(double x, double y) {
        Tracker tracker = new Tracker();
        around.speed(0, 0);
        link(tracker, 4.5, 0, 0);
        see(Place.RIGHT, Kind.CAR, x, y, 300);
        assertEquals("before the tracker has said something", 2, around.read(300, out));
        street.post.found[0].track = tracker.tracks[0].id;
        around.linked(Place.RIGHT, street.post, tracker);
        return around.read(300, out);
    }

    /** Without any picture between two looks both places together tell the speed. */
    @Test
    public void twoLooksAtOneThingGiveItsSpeed() {
        Tracker tracker = new Tracker();
        around.speed(80, 0);
        link(Place.FRONT, tracker, 0, 9, 0);
        see(Place.FRONT, Kind.CAR, 0, 9, 1000);
        around.speed(80, 1000);
        if (around.read(1000, out) == 2) {
            street.post.found[0].track = tracker.tracks[0].id;
            around.linked(Place.FRONT, street.post, tracker);
        }
        assertEquals(9, only(1600).y, 3);
    }

    private static void shift(Tracker tracker, float[] a, float[] b) {
        Detection from = new Detection();
        Detection to = new Detection();
        from.set(0, 1, a[0], a[1], a[2], a[3]);
        to.set(0, 1, b[0], b[1], b[2], b[3]);
        Street.view(Place.RIGHT).toPicture(from);
        Street.view(Place.RIGHT).toPicture(to);
        float dx = (to.left + to.right - from.left - from.right) / 2;
        float dy = (to.top + to.bottom - from.top - from.bottom) / 2;
        tracker.tracks[0].left += dx;
        tracker.tracks[0].right += dx;
        tracker.tracks[0].top += dy;
        tracker.tracks[0].bottom += dy;
    }

    /** A picture that does not move says something only in a standing car. */
    @Test
    public void aStillPictureInADrivingCarProvesNothing() {
        Tracker tracker = new Tracker();
        around.speed(36, 0);
        link(tracker, 4, 3, 0);
        around.followed(Place.RIGHT, tracker, 500);
        assertEquals(600, only(600).ageMs);
        around.speed(0, 700);
        around.followed(Place.RIGHT, tracker, 800);
        assertEquals(0, only(800).ageMs);
    }

    @Test
    public void moreThingsThanRoomIsNoError() {
        for (int look = 0; look < 6; look++) {
            for (Place p : Street.PLACES) {
                street.empty();
                for (int i = 0; i < 30; i++) street.with(Kind.PERSON, 0.8f, i / 32f, 0.3f + look * 0.05f, i / 32f + 0.02f, 0.5f + look * 0.08f);
                look(p, look * 40);
            }
        }
        assertTrue(around.read(200, out) <= Around.MAX);
        around.clear();
        assertEquals(0, around.read(200, out));
    }

    /** A look takes time. When its answer comes, another view has already moved the thing on, and the car has turned. */
    @Test
    public void anOlderPictureInATurnFitsToo() {
        around.speed(18, 0);
        around.turn(25, 0);
        see(Place.FRONT, Kind.CAR, 0, 9, 0);
        see(Place.FRONT, Kind.CAR, 0, 9, 0);
        // The same standing car 0.8 s later: 4 m nearer and 20 degrees more to the left.
        double c = Math.cos(Math.toRadians(20));
        double s = Math.sin(Math.toRadians(20));
        double y = 9 + 1.25 - 4 * (1 + c) / 2;
        double x = -s * y + 4 * s / 2;
        around.traffic(Traffic.UNKNOWN);
        double ty = c * y - 1.25;
        see(Place.LEFT, Kind.CAR, x, ty, 800);
        AroundThing t = only(800);
        double bx = t.x;
        double by = t.y;
        // The late answer about the picture of the beginning says nothing new.
        see(Place.FRONT, Kind.CAR, 0, 9, 0);
        t = only(800);
        assertEquals(bx, t.x, 0.3);
        assertEquals(by, t.y, 0.4);
    }

    private void toPicture(Place p) {
        for (int i = 0; i < street.post.count; i++) Street.view(p).toPicture(street.post.found[i]);
    }

    /** Two cameras follow it. When one of them loses it, the other one goes on. */
    @Test
    public void theOtherCameraGoesOn() {
        Tracker front = new Tracker();
        Tracker right = new Tracker();
        around.speed(0, 0);
        link(Place.FRONT, front, 4, 6, 0);
        link(Place.RIGHT, right, 4, 6, 100);
        assertEquals(1, around.read(100, out));
        right.tracks[0].lost = true;
        for (long ms = 200; ms <= 2600; ms += 200) {
            around.followed(Place.RIGHT, right, ms);
            around.followed(Place.FRONT, front, ms);
        }
        AroundThing t = only(2600);
        assertEquals(4, t.x, 0.7);
        assertEquals(6, t.y, 1);
        assertSame(AroundThing.State.SEEN, t.state);
    }

    /** All followed pictures lean on one look: a wrong place does not become a sure one by them. */
    @Test
    public void followingDoesNotMakeSure() {
        Tracker tracker = new Tracker();
        around.speed(0, 0);
        link(tracker, 5.2, 3, 0);
        double before = around.bodies[0].p[0];
        for (long ms = 60; ms <= 1500; ms += 60) around.followed(Place.RIGHT, tracker, ms);
        assertTrue(before + " " + around.bodies[0].p[0], around.bodies[0].p[0] > 0.8 * before);
        see(Place.RIGHT, Kind.CAR, 4, 2.4, 1560);
        only(1560);
    }

    /** The speed ends at a moment before the one until which a thing is known already. */
    @Test
    public void anUnknownSpeedThatComesLateIsNoJump() {
        for (int i = 0; i < 8; i++) {
            around.speed(36, i * 300);
            see(Place.FRONT, Kind.CAR, 0, 8, i * 300);
        }
        around.speed(Float.NaN, 2050);
        for (int i = 8; i < 11; i++) see(Place.FRONT, Kind.CAR, 0, 8, i * 300);
        assertEquals(8, only(3700).y, 1.5);
    }

    /** The car drives backwards towards a standing one, and away from the one before it. */
    @Test
    public void backwards() {
        for (int i = 0; i <= 6; i++) {
            around.gps(7.2f, true, 180, i * 500, i * 500);
            street.empty().with(Place.REAR, Kind.CAR, 1, -10 + i, 0.8f);
            look(Place.REAR, i * 500);
            street.empty().with(Place.FRONT, Kind.CAR, -3, 6 + i, 0.8f);
            look(Place.FRONT, i * 500);
        }
        assertEquals(2, around.read(3500, out));
        AroundThing rear = out[0].y < 0 ? out[0] : out[1];
        AroundThing front = out[0].y < 0 ? out[1] : out[0];
        assertEquals(-3.3, rear.y, 0.5);
        assertEquals(Way.STANDING, rear.way);
        assertEquals("the one we come nearer to is in our way", Lane.OWN, rear.lane);
        assertEquals(12.7, front.y, 1);
        assertEquals(Lane.LEFT, front.lane);
        assertTrue("what stands has no direction of movement", Float.isNaN(rear.heading));
    }

    /** The picture of the rear camera comes as in a mirror; its right edge is the right side. */
    @Test
    public void rightIsRightInTheMirroredRearView() {
        for (double x = -3.4; x <= 3.4; x += 6.8) {
            around.clear();
            see(Place.REAR, Kind.CAR, x, -8, 0);
            see(Place.REAR, Kind.CAR, x, -8, 300);
            float middle = (street.post.found[0].left + street.post.found[0].right) / 2;
            assertEquals("in the strip", x > 0, middle > 0.5f);
            assertEquals(x > 0 ? Lane.RIGHT : Lane.LEFT, only(300).lane);
        }
    }

    /** The same road seen in a mirror, with the traffic on the other side, gives the same answers on the other side. */
    @Test
    public void rightHandTrafficIsTheMirrorImage() {
        Around other = Street.around();
        other.traffic(Traffic.RIGHT_HAND);
        Street mirror = new Street();
        AroundThing[] there = new AroundThing[Around.MAX];
        for (int i = 0; i < there.length; i++) there[i] = new AroundThing();
        Random random = new Random(5);
        int seen = 0;
        for (int run = 0; run < 60; run++) {
            around.clear();
            other.clear();
            float turn = random.nextInt(3) * 8 - 8;
            double x = random.nextDouble() * 9 - 4.5;
            double y = 12;
            double speed = random.nextInt(4) * 8 - 16;
            for (int k = 0; k < 6; k++, y += speed * 0.3) {
                long ms = run * 10_000 + k * 300;
                around.speed(36, ms);
                other.speed(36, ms);
                around.turn(turn, ms);
                other.turn(-turn, ms);
                double off = x + random.nextGaussian() * 0.3;
                if (y < 6 || y > 25) break;
                street.empty().with(Place.FRONT, Kind.CAR, off, y, 0.8f);
                mirror.empty().with(Place.FRONT, Kind.CAR, -off, y, 0.8f);
                around.look(Place.FRONT, street.look(), START, ms);
                other.look(Place.FRONT, mirror.look(), START, ms);
                int n = around.read(ms, out);
                assertEquals(n, other.read(ms, there));
                for (int i = 0; i < n; i++, seen++) {
                    assertEquals(-out[i].x, there[i].x, 0.02);
                    assertEquals(out[i].way, there[i].way);
                    assertEquals(turned(out[i].lane), there[i].lane);
                }
            }
        }
        assertTrue("only " + seen, seen > 150);
    }

    /** The user has chosen a ready lens for another recorder: good for the detector, but its metres mean nothing. */
    @Test
    public void onlyAMeasuredCameraGivesMetres() {
        SourceConfig c = SourceConfig.recorder(Place.FRONT);
        assertTrue(around.view(c.place, WideView.of(c), c.mirror));
        c.laid = true;
        c.lens = LensShape.FISHEYE.toString();
        c.clean();
        assertFalse(around.view(c.place, WideView.of(c), c.mirror));
        see(Place.FRONT, Kind.CAR, 0, 6, 0);
        assertEquals(0, around.read(0, out));
    }

    private static Lane turned(Lane l) {
        switch (l) {
            case LEFT: return Lane.RIGHT;
            case RIGHT: return Lane.LEFT;
            case FAR_LEFT: return Lane.FAR_RIGHT;
            case FAR_RIGHT: return Lane.FAR_LEFT;
            default: return l;
        }
    }

    /** The drawing takes a box with a record only once, also a second box around the same thing. */
    @Test
    public void aRecordKnowsItsBoxesInEachView() {
        Tracker front = new Tracker();
        for (int i = 0; i < 2; i++) {
            street.empty().with(Place.FRONT, Kind.CAR, 0, 7, 0.8f);
            float[] b = Street.box(Place.FRONT, Kind.CAR, 0, 7);
            street.with(Kind.VAN, 0.6f, b[0], b[1] + 0.12f, b[2], b[3]);
            PostProcess post = street.look();
            around.look(Place.FRONT, post, START, i * 300);
            front.update(post, i * 300, 1500, START);
            around.linked(Place.FRONT, post, front);
        }
        AroundThing t = only(300);
        assertTrue(front.count > 0);
        for (int i = 0; i < front.count; i++) assertTrue("box " + i, t.marked(Place.FRONT, front.tracks[i].id));
        assertFalse("numbers count for one view", t.marked(Place.REAR, front.tracks[0].id));
        assertFalse(t.marked(Place.FRONT, 999));
    }

    /** The tracker of a view can go on with another thing. Its alert must not be drawn on the other side of the car. */
    @Test
    public void aBoxDoesNotStayWithARecordOnAnotherSide() {
        Tracker tracker = new Tracker();
        around.speed(0, 0);
        link(tracker, 4, 3, 0);
        int id = tracker.tracks[0].id;
        around.measure(Place.RIGHT, tracker, 0);
        assertTrue(only(0).marked(Place.RIGHT, id));
        assertFalse(Float.isNaN(tracker.tracks[0].gap));
        around.bodies[0].x = -5;
        around.bodies[0].y = -9;
        around.measure(Place.RIGHT, tracker, 0);
        assertFalse(only(0).marked(Place.RIGHT, id));
        assertTrue("and its place says nothing about the box", Float.isNaN(tracker.tracks[0].gap));
    }

    /** One picture that stands still says nothing about what the other cameras see. */
    @Test
    public void aViewWithoutPicturesTakesOnlyItsOwnThings() {
        see(Place.FRONT, Kind.CAR, 0, 8, 1000);
        street.empty().with(Place.REAR, Kind.CAR, 0, -8, 0.8f);
        look(Place.REAR, 1000);
        assertEquals(2, around.read(1000, out));
        around.clear(Place.FRONT);
        assertEquals(-8, only(1000).y, 1.5);
        assertTrue(around.sees());
    }

    @Test
    public void withoutMeasuredCamerasThereAreNoPlaces() {
        Around none = new Around(CarCameras.first(), Traffic.UNKNOWN);
        assertFalse(none.sees());
        none.view(Place.FRONT, Street.view(Place.FRONT), false);
        assertTrue(none.sees());
        none.view(Place.FRONT, null, false);
        assertFalse(none.sees());
    }

    /** Who comes towards us is told only while the own car stands, and not without its speed. */
    @Test
    public void knowsWhetherTheOwnCarStands() {
        assertFalse(around.stands(0));
        around.speed(3, 0);
        assertTrue(around.stands(1000));
        assertFalse("an old speed", around.stands(9000));
        around.speed(10, 9000);
        assertFalse(around.stands(9000));
        around.speed(-10, 10_000);
        assertFalse("backwards", around.stands(10_000));
    }

    /** A drawing needs no new picture while nothing in it would be different. */
    @Test
    public void theLookChangesOnlyWithSomethingToSee() {
        assertEquals(0, around.look(1000));
        around.speed(0, 0);
        for (int i = 0; i < 6; i++) see(Place.FRONT, Kind.CAR, 0, 8, i * 300);
        long first = around.look(1500);
        assertNotEquals(0, first);
        assertEquals("it stands", first, around.look(1550));
        assertNotEquals("it fades without a look", first, around.look(2700));
        street.empty();
        look(Place.FRONT, 1800);
        assertNotEquals("it fades sooner when it was not found", around.look(2250), around.look(2450));
        assertEquals("it is gone", 0, around.look(9000));
    }

    /** In a bend the own way goes aside; the drawing shows the road straight. */
    @Test
    public void besideTheOwnWayAndBesideTheCarAreTheSameOnAStraightRoad() {
        around.speed(36, 1000);
        see(Place.FRONT, Kind.CAR, 3.4, 8, 1000);
        AroundThing t = only(1000);
        assertEquals(t.x, t.aside, 0.01);
    }

    /**
     * A look finds a thing that is a new record at first and then joins one that another camera knows. The box, its angles and its
     * view belong together: once only the box went over, and the next picture was compared with nothing.
     */
    @Test
    public void theMatchOfAJoinedRecordGoesOverWhole() {
        Body known = new Body();
        Body fresh = new Body();
        OwnWay own = new OwnWay();
        int right = Place.RIGHT.ordinal();
        known.begin(1, spot(Place.FRONT, 4, 6), Place.FRONT.ordinal(), 1000, own);
        known.matched = false;
        // Its picture is older than the newest one of the other camera, because a look takes time.
        Spot seen = spot(Place.RIGHT, 4, 6);
        fresh.begin(2, seen, right, 800, own);
        known.join(fresh);
        assertTrue(known.matched);
        assertSame(seen.from, known.from);
        assertEquals("the number of the box is looked for in this view", right, known.view);
        assertEquals(Kind.CAR, known.spots[right].kind);
        assertEquals(seen.middleX, known.spots[right].middleX, 0);
        assertEquals(seen.low, known.spots[right].low, 0);
    }

    private static Spot spot(Place p, double x, double y) {
        Spot s = new Spot();
        float[] b = Street.box(p, Kind.CAR, x, y);
        s.from = new Detection();
        s.from.set(0, 0.8f, b[0], b[1], b[2], b[3]);
        s.kind = Kind.CAR;
        s.score = 0.8f;
        Street.ground(p).place(s.from, s);
        return s;
    }

    /** Things jump, change their names and are missed. Nothing of that may end the thread that all of Radar runs on. */
    @Test
    public void confusingLooksEndNothing() {
        String bad = "";
        // Seven of these ended in an exception once.
        for (int seed = 450; seed < 1800; seed++) {
            try {
                confusing(new Random(seed));
            } catch (RuntimeException e) {
                bad += " " + seed;
            }
        }
        assertEquals("", bad);
    }

    private static void confusing(Random random) {
        Kind[] kinds = {Kind.CAR, Kind.PERSON, Kind.THREE_WHEELER};
        Around around = Street.around();
        Street street = new Street();
        Tracker[] trackers = new Tracker[Street.PLACES.length];
        for (int i = 0; i < trackers.length; i++) trackers[i] = new Tracker();
        int n = 1 + random.nextInt(3);
        double[] x = new double[n];
        double[] y = new double[n];
        Kind[] kind = new Kind[n];
        for (int i = 0; i < n; i++) {
            x[i] = random.nextDouble() * 8 - 4;
            y[i] = random.nextDouble() * 16 - 8;
            kind[i] = kinds[random.nextInt(kinds.length)];
        }
        for (long ms = 0; ms < 20_000; ms += 200) {
            around.speed(10, ms);
            int v = random.nextInt(trackers.length);
            Place p = Street.PLACES[v];
            street.empty();
            for (int i = 0; i < n; i++) {
                if (random.nextInt(5) == 0) continue;
                Kind k = random.nextInt(6) == 0 ? kinds[random.nextInt(kinds.length)] : kind[i];
                street.with(p, k, x[i] + random.nextGaussian() * 0.6, y[i] + random.nextGaussian() * 1.2, 0.6f);
            }
            PostProcess post = street.look();
            around.look(p, post, START, ms);
            for (int i = 0; i < post.count; i++) Street.view(p).toPicture(post.found[i]);
            trackers[v].update(post, ms, 3000, START);
            around.linked(p, post, trackers[v]);
            for (int i = 0; i < trackers.length; i++) around.followed(Street.PLACES[i], trackers[i], ms + 100);
        }
    }
}
