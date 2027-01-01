/*
 * Copyright 2027 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.Tracker;
import com.hadesvault.radar.core.source.Place;

import org.junit.Before;
import org.junit.Test;

/** When two records are one thing, and when they never are. */
public class TwinsTest {
    private final Around around = Street.around();
    private final Street street = new Street();
    private final AroundThing[] out = new AroundThing[Around.MAX];

    @Before
    public void stand() {
        for (int i = 0; i < out.length; i++) out[i] = new AroundThing();
        around.speed(0, 0);
    }

    private void look(Place p, long ms) {
        around.look(p, street.look(), 0.4f, ms);
        street.empty();
    }

    private void see(Place p, Kind k, double x, double y, long ms) {
        street.empty().with(p, k, x, y, 0.8f);
        look(p, ms);
    }

    /** With another name than its size says. */
    private void see(Place p, Kind name, double wide, double along, double high, double x, double y, long ms) {
        float[] b = Street.part(p, wide, along, high, x, y);
        street.empty().with(name, 0.8f, b);
        look(p, ms);
    }

    private int count(Kind.Group g) {
        int n = 0;
        for (int i = 0; i < around.count; i++) if (around.bodies[i].kind.group == g) n++;
        return n;
    }

    /** A two-wheeler right beside a car, each seen by another camera. */
    @Test
    public void aTwoWheelerIsNeverAPartOfACar() {
        for (int i = 0; i < 6; i++) {
            see(Place.FRONT, Kind.CAR, 3, 6, i * 400);
            see(Place.RIGHT, Kind.MOTORCYCLE, 2.9, 5.4, i * 400 + 200);
        }
        assertEquals(1, count(Kind.Group.VEHICLE));
        assertEquals(1, count(Kind.Group.CYCLE));
        assertEquals(2, around.read(2200, out));
    }

    /** The number of a box can go over to the next thing in the same direction. It takes nobody with it. */
    @Test
    public void aNumberThatGoesOverEndsNoTwoWheeler() {
        Kind[][] pairs = {{Kind.MOTORCYCLE, Kind.CAR}, {Kind.PERSON, Kind.CAR}, {Kind.CAR, Kind.MOTORCYCLE}, {Kind.CAR, Kind.CAR}};
        for (Kind[] pair : pairs) {
            around.clear();
            Tracker tracker = new Tracker();
            for (int i = 0; i < 5; i++) {
                street.empty().with(Place.RIGHT, pair[0], 4.5, 0, 0.8f);
                around.look(Place.RIGHT, street.look(), 0.4f, i * 300);
                tracker.update(street.post, i * 300, 5000, 0.4f);
                around.linked(Place.RIGHT, street.post, tracker);
            }
            street.empty().with(Place.RIGHT, pair[1], 9, 1, 0.8f);
            around.look(Place.RIGHT, street.look(), 0.4f, 1500);
            street.post.found[0].track = tracker.tracks[0].id;
            around.linked(Place.RIGHT, street.post, tracker);
            boolean one = pair[0] == pair[1];
            assertEquals(pair[0] + " " + pair[1], one ? 1 : 2, around.count);
            assertTrue(pair[0] + " " + pair[1], count(pair[0].group) > 0);
        }
    }

    @Test
    public void nobodyIsAPartOfAVehicle() {
        for (Kind who : new Kind[]{Kind.PERSON, Kind.COW, Kind.DOG, Kind.BICYCLE}) {
            around.clear();
            for (int i = 0; i < 5; i++) {
                see(Place.FRONT, Kind.VEHICLE, 3, 6, i * 400);
                see(Place.RIGHT, who, 2.8, 5, i * 400 + 200);
            }
            assertEquals(who.name(), 1, count(who.group));
            assertEquals(who.name(), 2, around.read(1800, out));
        }
    }

    /** The first look from far called it a vehicle. */
    @Test
    public void aTwoWheelerWithAWrongNameAtFirstStaysOne() {
        see(Place.FRONT, Kind.VEHICLE, 0.7, 2, 1.5, 1.5, 6, 0);
        see(Place.FRONT, Kind.MOTORCYCLE, 1.5, 6, 300);
        see(Place.FRONT, Kind.MOTORCYCLE, 1.5, 6, 600);
        assertEquals(1, around.read(600, out));
    }

    /** But no person was ever "a vehicle". */
    @Test
    public void aPersonIsNoVehicleWithAWrongName() {
        see(Place.FRONT, Kind.VEHICLE, 1.7, 4.2, 1.5, 3, 6, 0);
        for (int i = 1; i < 5; i++) see(Place.RIGHT, Kind.PERSON, 3, 5, i * 300);
        assertEquals(1, count(Kind.Group.PERSON));
    }

    /** One box for both is common when they walk close together; it makes them no single person. */
    @Test
    public void twoPeopleSideBySideStayTwo() {
        float[] a = Street.box(Place.LEFT, Kind.PERSON, -3.0, 0.4);
        float[] b = Street.box(Place.LEFT, Kind.PERSON, -3.0, 0.85);
        assertTrue("their boxes overlap", Math.min(a[2], b[2]) > Math.max(a[0], b[0]));
        street.empty().with(Kind.PERSON, 0.8f, a).with(Kind.PERSON, 0.8f, b);
        look(Place.LEFT, 0);
        assertEquals(2, around.count);
        for (int i = 1; i < 4; i++) {
            see(Place.LEFT, Kind.PERSON, -3.0, 0.6, i * 300);
            assertEquals("look " + i, 2, around.count);
        }
    }

    /** Also when the two boxes lie over each other, and when nothing remembers that one look has found both. */
    @Test
    public void whatOneCameraSeesNeverJoinsTwoPeople() {
        see(Place.FRONT, Kind.PERSON, 1, 5, 0);
        Body a = around.bodies[0];
        Body b = new Body();
        b.begin(9, a.spots[0], 0, 0, new OwnWay());
        b.x = a.x;
        b.y = a.y;
        Twins twins = new Twins(Street.CAR);
        twins.look();
        assertEquals(Twins.NO, twins.test(a, b, new OwnWay(), 0));
        twins.both(a, b, 0, 0);
        assertTrue(twins.areApart(a.id, b.id, 0));
    }

    private void both(Kind a, Kind b, double x, double y, double dx, double dy, int looks) {
        around.clear();
        for (int i = 0; i < looks; i++) {
            street.empty().with(Place.FRONT, a, x, y, 0.8f).with(Place.FRONT, b, x + dx, y + dy, 0.8f);
            look(Place.FRONT, i * 300);
        }
    }

    /** Seen as two in every look: their boxes share much, but not all. */
    @Test
    public void twoMotorcyclesNextToEachOtherStayTwo() {
        for (Kind k : new Kind[]{Kind.MOTORCYCLE, Kind.BICYCLE}) {
            for (double x = -3; x <= 3; x += 0.5) {
                both(k, k, x, 6, 0.9, 0.3, 12);
                assertEquals(k + " at " + x, 2, around.count);
            }
        }
    }

    @Test
    public void aRiderAndHisMachineAreTogetherAndSomebodyBesideItIsNot() {
        Body machine = new Body();
        Body who = new Body();
        machine.id = 1;
        who.id = 2;
        Spot m = machine.spots[0];
        Spot w = who.spots[0];
        m.kind = Kind.MOTORCYCLE;
        m.boxLeft = 0.4;
        m.boxRight = 0.5;
        m.boxTop = 0.5;
        m.boxBottom = 0.8;
        w.boxTop = 0.3;
        w.boxBottom = 0.7;
        Object[][] cases = {{Kind.PERSON, 0.42, 0.47, true}, {Kind.PERSON, 0.46, 0.51, false}, {Kind.COW, 0.42, 0.47, false},
                {Kind.MOTORCYCLE, 0.4, 0.48, true}, {Kind.MOTORCYCLE, 0.42, 0.52, false}};
        for (Object[] c : cases) {
            Twins twins = new Twins(Street.CAR);
            w.kind = (Kind) c[0];
            w.boxLeft = (double) c[1];
            w.boxRight = (double) c[2];
            twins.both(machine, who, 0, 1000);
            assertEquals(c[0] + " from " + c[1], c[3], !twins.areApart(1, 2, 1100));
        }
    }

    @Test
    public void onePersonForTwoCamerasIsOne() {
        for (int i = 0; i < 4; i++) {
            see(Place.FRONT, Kind.PERSON, -2.5, 4, i * 400);
            see(Place.LEFT, Kind.PERSON, -2.5, 4, i * 400 + 200);
        }
        assertEquals(1, around.read(1400, out));
    }

    /** Two cars behind each other are as long as a bus. Nobody has seen anything high. */
    @Test
    public void twoCarsAreNoBus() {
        for (int i = 0; i < 6; i++) {
            see(Place.FRONT, Kind.VEHICLE, -3.2, 6, i * 400);
            see(Place.LEFT, Kind.VEHICLE, -3.2, 0.5, i * 400 + 200);
        }
        int n = around.read(2200, out);
        assertEquals(2, n);
        for (int i = 0; i < n; i++) assertTrue("" + out[i].along, out[i].along < 6);
    }

    @Test
    public void aCarNeverBecomesLong() {
        for (int i = 0; i < 12; i++) {
            see(Street.PLACES[i % 2 * 3], Kind.VEHICLE, 1.7, 4.2, 1.5, 3.2, 5, i * 200);
            int n = around.read(i * 200, out);
            for (int k = 0; k < n; k++) assertTrue("" + out[k].along, out[k].along < 6);
        }
    }

    /** Higher than any car, twice: it is a bus, and grows away from the end that is near us. */
    @Test
    public void aHighVehicleGrowsFromItsNearEnd() {
        double near = Double.NaN;
        float along = 0;
        for (int i = 0; i < 12; i++) {
            see(Place.FRONT, Kind.VEHICLE, 2.9, 11, 2.7, 0, 13, i * 300);
            for (int ms = 0; ms < 300; ms += 50) {
                assertEquals(1, around.read(i * 300 + ms, out));
                double end = out[0].y - out[0].along / 2;
                if (!Double.isNaN(near)) assertEquals("the near end at " + i, near, end, 0.5);
                assertTrue("at once", out[0].along - along < 5);
                near = end;
                along = out[0].along;
            }
        }
        assertEquals(11, along, 0.1);
        assertTrue("the far end was never seen", out[0].openFront);
        assertFalse(out[0].openRear);
    }

    /** A bus beside us: each camera sees another part of it. Together they have seen both ends. */
    @Test
    public void theHalvesOfABusBecomeOneLongThing() {
        Place[] turns = {Place.LEFT, Place.REAR, Place.FRONT};
        long from = 0;
        for (double y : new double[]{-4, -2, 2}) {
            around.clear();
            around.speed(0, from += 10_000);
            double end = Double.NaN, far = Double.NaN;
            for (int i = 0; i < 12; i++) {
                float[] b = Street.part(turns[i % 3], 2.5, 11, 2.9, -4, y);
                if (b != null && b[2] - b[0] > 0.01) street.empty().with(Kind.VEHICLE, 0.8f, b);
                look(turns[i % 3], from + i * 300);
                for (int ms = 0; ms < 300 && i > 2; ms += 50) {
                    assertEquals("one at " + y, 1, around.read(from + i * 300 + ms, out));
                    if (!Double.isNaN(end)) {
                        assertEquals("no jump at " + y, end, out[0].y - out[0].along / 2, 0.5);
                        assertEquals("no jump at " + y, far, out[0].y + out[0].along / 2, 0.5);
                    }
                    end = out[0].y - out[0].along / 2;
                    far = out[0].y + out[0].along / 2;
                }
            }
            assertEquals(11, out[0].along, 0.1);
            // Its place is that of the end that was seen last, and the figure still slides there.
            assertEquals(y, out[0].y, 3.5);
            assertEquals(-4, out[0].x, 0.6);
        }
    }

    @Test
    public void highMeansHigherThanACar() {
        street.empty();
        Street s = street.with(Kind.VEHICLE, 0.8f, Street.part(Place.FRONT, 2.5, 11, 2.9, -3.5, 13))
                .with(Kind.VEHICLE, 0.8f, Street.part(Place.FRONT, 1.7, 4.2, 1.6, 2.5, 8));
        int tall = 0;
        for (int i = 0; i < s.look().count; i++) if (Tall.bus(Place.FRONT, s.post.found[i], s.post.kinds[i])) tall++;
        assertEquals(1, tall);
        assertFalse("a three-wheeler is high and no bus",
                Tall.bus(Place.FRONT, s.post.found[0], Kind.THREE_WHEELER) || Tall.bus(Place.FRONT, s.post.found[1], Kind.THREE_WHEELER));
    }

    /** One look has found both, so a place that says something else is wrong, for four seconds. */
    @Test
    public void whatWasSeenAsTwoStaysTwoForAWhile() {
        street.empty().with(Place.FRONT, Kind.CAR, 0, 7, 0.8f).with(Place.FRONT, Kind.CAR, 2.2, 7, 0.8f);
        look(Place.FRONT, 0);
        assertEquals(2, around.count);
        Body a = around.bodies[0];
        Body b = around.bodies[1];
        b.x = a.x;
        b.y = a.y;
        Twins twins = new Twins(Street.CAR);
        // The same pair, once seen as two and once not.
        twins.look();
        b.spots[0].copy(a.spots[0]);
        assertEquals(Twins.ONE, twins.test(a, b, new OwnWay(), 0));
        Twins other = new Twins(Street.CAR);
        other.look();
        b.spots[0].boxLeft += 0.5;
        b.spots[0].boxRight += 0.5;
        other.both(a, b, 0, 0);
        assertEquals(Twins.NO, other.test(a, b, new OwnWay(), 0));
        assertEquals(Twins.NO, other.test(a, b, new OwnWay(), 1500));
        for (Body x : new Body[]{a, b}) x.spots[0].ms = x.atMs = Twins.APART_MS + 1;
        other.look();
        assertEquals(Twins.ONE, other.test(a, b, new OwnWay(), Twins.APART_MS + 1));
    }

    /** What was beside the one is beside both of them, after they have become one. */
    @Test
    public void whatWasBesideTheOtherOneStaysBeside() {
        street.empty().with(Place.FRONT, Kind.CAR, 0, 7, 0.8f).with(Place.FRONT, Kind.CAR, 2.2, 7, 0.8f);
        look(Place.FRONT, 0);
        Body a = around.bodies[0];
        Body b = around.bodies[1];
        Twins twins = new Twins(Street.CAR);
        twins.look();
        twins.both(a, b, 0, 0);
        twins.joined(99, b.id);
        b.id = 99;
        b.x = a.x;
        b.y = a.y;
        b.spots[0].copy(a.spots[0]);
        assertEquals(Twins.NO, twins.test(a, b, new OwnWay(), 1000));
    }

    /** A join must not take an alert away: for a second the nearer place counts. */
    @Test
    public void afterAJoinTheNearerPlaceCounts() {
        see(Place.RIGHT, Kind.CAR, 3, 0.5, 0);
        see(Place.RIGHT, Kind.CAR, 3, 0.5, 300);
        Body b = around.bodies[0];
        Tracker tracker = new Tracker();
        street.empty().with(Place.RIGHT, Kind.CAR, 3, 0.5, 0.8f);
        around.look(Place.RIGHT, street.look(), 0.4f, 600);
        Street.view(Place.RIGHT).toPicture(street.post.found[0]);
        tracker.update(street.post, 600, 1500, 0.4f);
        around.linked(Place.RIGHT, street.post, tracker);
        around.measure(Place.RIGHT, tracker, 600);
        float alone = tracker.tracks[0].gap;
        assertEquals(1.3, alone, 0.4);
        Body other = new Body();
        Spot s = new Spot();
        s.copy(b.spots[Place.RIGHT.ordinal()]);
        s.fits = true;
        s.x = 2.2;
        s.y = 0.5;
        s.xx = s.yy = 0.1;
        other.begin(77, s, Place.RIGHT.ordinal(), 600, new OwnWay());
        b.both(other);
        around.measure(Place.RIGHT, tracker, 700);
        assertTrue(tracker.tracks[0].gap + " after " + alone, tracker.tracks[0].gap < alone - 0.5);
        assertFalse("only for a second", b.both(1601));
        assertTrue(b.both(1600));
    }

    /** A new box that may be the other end of a bus is not drawn beside it at once; its box belongs to that one until then. */
    @Test
    public void aYoungVehicleWaitsButNotForLong() {
        see(Place.FRONT, Kind.CAR, 3, 6, 0);
        see(Place.FRONT, Kind.CAR, 3, 6, 300);
        see(Place.FRONT, Kind.CAR, 8, 6, 600);
        assertEquals(2, around.count);
        around.bodies[1].shown = true;
        around.bodies[1].matched = false;
        around.bodies[1].twin = around.bodies[0].id;
        around.bodies[1].twinMs = 600;
        around.bodies[1].mark(Place.RIGHT.ordinal(), 42);
        assertEquals(1, around.read(700, out));
        assertEquals(around.bodies[0].id, out[0].id);
        assertTrue(out[0].marked(Place.RIGHT, 42));
        around.bodies[0].seenMs = around.bodies[1].seenMs = 2200;
        assertEquals("but not for long", 2, around.read(2200, out));
    }

    @Test
    public void withoutRoomForItsBoxesNothingWaits() {
        see(Place.FRONT, Kind.CAR, 3, 6, 0);
        see(Place.FRONT, Kind.CAR, 8, 6, 300);
        around.bodies[1].twin = around.bodies[0].id;
        around.bodies[1].twinMs = 300;
        for (int i = 1; i <= Body.MARKS; i++) around.bodies[0].mark(0, i);
        around.bodies[1].mark(0, 42);
        assertEquals(2, around.read(300, out));
    }

    /** It drives out of the front view to the side, and nobody has looked there yet. */
    @Test
    public void whatGoesIntoAnotherViewWaitsForTheLookThere() {
        long seen = passes();
        long now = seen + Around.CARRY_MS + 200;
        int n = around.read(now, out);
        assertEquals(1, n);
        assertEquals(AroundThing.State.CARRIED, out[0].state);
        assertEquals(0, around.read(seen + Around.NEXT_MS + 1, out));
    }

    /** The other camera has looked and seen nothing. */
    @Test
    public void afterThatLookItIsGoneAsBefore() {
        long seen = passes();
        street.empty();
        look(Place.RIGHT, seen + 900);
        assertEquals(0, around.read(seen + Around.CARRY_MS + 200, out));
    }

    /** It comes towards us at walking speed until it is beside the bumper. */
    private long passes() {
        long ms = 0;
        for (double y = 7; y > 4.4; y -= 0.3, ms += 200) see(Place.FRONT, Kind.MOTORCYCLE, 3, y, ms);
        return ms - 200;
    }

    private double nearEnd() {
        return out[0].y - out[0].along / 2;
    }

    /** What was taken for a car is a lorry or a bus. The look that says so moves the middle at once, but not the figure. */
    @Test
    public void theNearEndRestsWhenTheFormChanges() {
        for (double[] size : new double[][]{{2.2, 7, 2.3}, {2.5, 11, 2.3}, {2.5, 11, 2.9}}) {
            around.clear();
            double near = Double.NaN;
            boolean changed = false;
            for (int i = 0; i < 24; i++) {
                boolean car = i < 4;
                double along = car ? 4.2 : size[1];
                float[] b = Street.part(Place.FRONT, car ? 1.7 : size[0], along, car ? 1.5 : size[2], -3.2, 6.5 + along / 2);
                street.empty().with(Kind.VEHICLE, 0.8f, b);
                street.look().found[0].notCar = !car;
                around.look(Place.FRONT, street.post, 0.4f, i * 300);
                changed |= around.bodies[0].form > 1;
                for (int ms = 0; ms < 300; ms += 50) {
                    if (around.read(i * 300 + ms, out) == 0) continue;
                    if (!Double.isNaN(near)) assertEquals(size[1] + " m at " + (i * 300 + ms), near, nearEnd(), 0.3);
                    near = nearEnd();
                }
            }
            assertTrue("another form", changed);
        }
    }

    /** As long as a bus, but no higher than a car: it can be two cars, so the drawing stays short at the end that is near us. */
    @Test
    public void whatOnlyLooksLongIsDrawnShort() {
        boolean learned = false;
        for (double y : new double[]{-12, 9, 11, 13, 16}) {
            around.clear();
            Place p = y > 0 ? Place.FRONT : Place.REAR;
            for (int i = 0; i < 12; i++) {
                float[] b = Street.part(p, 2.5, 11, 1.5, -3.3, y);
                street.empty().with(Kind.VEHICLE, 0.8f, b);
                street.look().found[0].notCar = true;
                around.look(p, street.post, 0.4f, i * 300);
                Body body = around.bodies[0];
                assertFalse(body.tall());
                learned |= body.form == Sizes.BUS;
                assertEquals(1, around.read(i * 300, out));
                assertTrue(out[0].along + " at " + y, out[0].along < Body.LONG);
                double end = Math.abs(out[0].y) - out[0].along / 2;
                if (i > 8) assertEquals("the near end at " + y, Math.abs(body.y) - body.along() / 2, end, 0.3);
            }
        }
        assertTrue(learned);
    }

    /** Beside us the nearest part of it is drawn, and never more than it covers. */
    @Test
    public void besideUsTheNearestPartIsDrawn() {
        Body b = new Body();
        see(Place.FRONT, Kind.VEHICLE, 3, 6, 0);
        b.begin(1, around.bodies[0].spots[0], 0, 0, new OwnWay());
        b.kind = Kind.VEHICLE;
        b.form = Sizes.BUS;
        b.x = -3;
        for (double y = -12; y <= 12; y += 0.5) {
            b.y = y;
            b.outline(Double.MAX_VALUE, 0);
            Outline o = b.outline;
            assertEquals(4.2, o.toAlong, 1e-6);
            assertTrue(Math.abs(o.toY) <= (11 - 4.2) / 2 + 1e-6);
            assertEquals("at " + y, Math.max(0, Math.abs(y) - (11 - 4.2) / 2), Math.abs(y + o.toY), 1e-5);
            assertEquals(-3 + 0.4, b.x + o.toX, 1e-5);
        }
    }

    /** A number of the tracker makes one record of an old and a new one. It keeps what was seen beside the new one. */
    @Test
    public void whatANumberJoinsStaysApartFromItsNeighbour() {
        Tracker tracker = new Tracker();
        for (int i = 0; i < 5; i++) {
            street.empty().with(Place.RIGHT, Kind.CAR, 4.5, 0, 0.8f);
            around.look(Place.RIGHT, street.look(), 0.4f, i * 300);
            tracker.update(street.post, i * 300, 5000, 0.4f);
            around.linked(Place.RIGHT, street.post, tracker);
        }
        int old = around.bodies[0].id;
        around.read(1499, out);
        float x = out[0].x, y = out[0].y;
        street.empty().with(Place.RIGHT, Kind.CAR, 9, 1, 0.8f).with(Place.RIGHT, Kind.CAR, 9, 6, 0.8f);
        around.look(Place.RIGHT, street.look(), 0.4f, 1500);
        Body next = null;
        int beside = 0;
        for (int i = 0; i < around.count; i++) {
            Body b = around.bodies[i];
            if (b.matched && Math.abs(b.y - 1) < 1) next = b;
            else if (b.matched) beside = b.id;
        }
        // It was still in doubt whether that one is drawn.
        next.twin = beside;
        next.twinMs = 1500;
        for (int i = 0; i < street.post.count; i++) street.post.found[i].track = street.post.found[i] == next.from ? tracker.tracks[0].id : 0;
        around.linked(Place.RIGHT, street.post, tracker);
        assertEquals(old, next.id);
        assertTrue(around.apart(old, beside, 1600));
        int n = around.read(1500, out);
        AroundThing figure = null;
        for (int i = 0; i < n; i++) if (out[i].id == old) figure = out[i];
        assertEquals("the figure slides there", 0, Math.hypot(figure.x - x, figure.y - y), 0.2);
    }

    /** The own speed can come or go in the second after a join. The time to contact stays the same. */
    @Test
    public void theSpeedOfTheOtherOneStaysRightWhenTheOwnSpeedComesOrGoes() {
        CarCameras car = Street.CAR;
        see(Place.FRONT, Kind.CAR, 0, 14, 0);
        Spot s = around.bodies[0].spots[0];
        for (boolean comes : new boolean[]{true, false}) {
            OwnWay own = new OwnWay();
            own.speed(0, comes ? Float.NaN : 36);
            Body b = new Body();
            Body o = new Body();
            b.begin(1, s, 0, 100, own);
            o.begin(2, s, 0, 100, own);
            o.fits = true;
            o.x = 0;
            o.y = 12;
            // Against us it comes nearer with 3 m/s.
            o.vx = 0;
            o.vy = comes ? -3 : 7;
            b.both(o);
            own.speed(300, comes ? 36 : Float.NaN);
            b.carry(300, own, car);
            b.carry(600, own, car);
            assertEquals(comes, b.otherGround);
            assertEquals(-3, b.otherVy - (b.otherGround ? own.speed(600) : 0), 1e-3);
            assertEquals(12 - 1.5, b.otherY, 0.01);
        }
    }

    /** The doubt can go and come again. The time in which it is not drawn does not begin anew. */
    @Test
    public void aDoubtThatComesBackDoesNotBeginTheTimeAgain() {
        java.util.Random g = new java.util.Random(5);
        int held = 0;
        for (int run = 0; run < 400; run++) {
            around.clear();
            long from = run * 20_000L;
            long began = -1;
            int young = 0;
            double x = 2 + g.nextDouble() * 3, y = -3 + g.nextDouble() * 8;
            for (int i = 0; i < 25; i++) {
                long ms = from + i * 200;
                around.speed(0, ms);
                boolean other = i == 2;
                float[] b = Street.part(other ? Place.RIGHT : Place.FRONT, 1.7, 4.2, 1.5, x + (other ? g.nextDouble() * 1.5 : g.nextGaussian() * 0.3),
                        y + (other ? g.nextDouble() * 5 - 2.5 : g.nextGaussian() * 0.6));
                if (b != null && b[2] - b[0] > 0.01) street.with(Kind.VEHICLE, 0.8f, b);
                look(other ? Place.RIGHT : Place.FRONT, ms);
                // Its box is still followed in the other picture.
                for (int k = 0; k < around.count; k++) around.bodies[k].keptMs = ms;
                int n = around.read(ms, out);
                int hidden = 0;
                for (int k = 0; k < around.count; k++) {
                    boolean drawn = !around.bodies[k].shown;
                    for (int o = 0; o < n; o++) drawn |= out[o].id == around.bodies[k].id;
                    if (!drawn) hidden = around.bodies[k].id;
                }
                if (hidden != 0 && hidden != young) {
                    began = ms;
                    held++;
                }
                if (hidden != 0) assertTrue("run " + run + ": " + (ms - began), ms - began < 1600);
                young = hidden != 0 ? hidden : young;
            }
        }
        assertTrue(held > 20);
    }

    /** While the own car drives backwards, only what a camera has just seen chooses the side to look at. */
    @Test
    public void aCalculatedPlaceChoosesNoSide() {
        long seen = passes();
        assertEquals(Place.RIGHT, around.side(seen + 100));
        long now = seen + Around.CARRY_MS + 200;
        assertEquals("still drawn", 1, around.read(now, out));
        around.side(now);
        assertNull(around.side(seen + 100 + 3001));
    }
}
