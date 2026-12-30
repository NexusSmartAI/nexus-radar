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
import com.hadesvault.radar.core.detect.PostProcess;
import com.hadesvault.radar.core.detect.Tracker;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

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

    private void link(Tracker tracker, double x, double y, long ms) {
        see(Place.RIGHT, Kind.CAR, x, y, ms);
        PostProcess post = street.post;
        for (int i = 0; i < post.count; i++) Street.view(Place.RIGHT).toPicture(post.found[i]);
        tracker.update(post, ms, 700, START);
        around.linked(Place.RIGHT, post, tracker);
    }

    /** The place of a box can jump by metres. When its tracker says that it is still the same thing, it is one. */
    @Test
    public void whatOneCameraFollowedIsOneThing() {
        assertEquals(1, afterAJump(9, 1));
        assertEquals("with the number that it had", 1, out[0].id);
        assertEquals("at the place that was seen last", 9, out[0].x, 1);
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
}
