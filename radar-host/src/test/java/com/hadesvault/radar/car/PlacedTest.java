/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.Watch;
import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.around.AroundThing;
import com.hadesvault.radar.core.around.Lane;
import com.hadesvault.radar.core.around.Traffic;
import com.hadesvault.radar.core.around.Way;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

import java.util.Random;

/** Where a thing with a place in metres is drawn. */
public class PlacedTest {
    /** Card, tall card, page, widget, small widget. */
    private static final int[][] SIZES = {{520, 392, 1}, {540, 487, 1}, {256, 487, 1}, {256, 423, 1}, {1280, 720, 1}, {914, 514, 0}, {320, 180, 1}, {240, 160, 1}};
    private final Placed things = new Placed();
    private final Metres m = new Metres();
    private Stage stage = new Stage(520, 392, 18, true, Stage.Scale.DRIVE);
    private long now = 1000;
    private int moreSigns;

    private void draw() {
        things.update(m.state(), stage, now);
    }

    private Things.Thing of(AroundThing t) {
        for (int i = 0; i < things.count; i++) if (things.all[i].source.isEmpty() && things.all[i].id == t.id) return things.all[i];
        return null;
    }

    /** From the middle of the own car, to the right and down, in metres. */
    private float x(Things.Thing t) {
        return t.x;
    }

    private float y(Things.Thing t) {
        return -t.y;
    }

    @Test
    public void aThingIsDrawnInItsLane() {
        for (int[] z : SIZES) {
            stage = new Stage(z[0], z[1], 18, z[2] == 1, Stage.Scale.DRIVE);
            for (Kind k : new Kind[]{Kind.CAR, Kind.BUS, Kind.MOTORCYCLE, Kind.PERSON}) {
                for (double y : new double[]{-15, -6, 6, 15}) {
                    m.all.clear();
                    // The place is a little wrong, but the lane is known.
                    AroundThing own = m.add(k, 1.7, y, Lane.OWN);
                    draw();
                    Things.Thing t = of(own);
                    assertTrue(k + " on " + z[0], Math.abs(x(t)) < Stage.LANE);
                    assertEquals("before is above", y > 0, y(t) < 0);
                    m.all.clear();
                    AroundThing right = m.add(k, 2, y, Lane.RIGHT);
                    AroundThing left = m.add(k, -3.4, y, Lane.LEFT);
                    draw();
                    if (of(right) != null) assertTrue(k + " on " + z[0], x(of(right)) > Stage.LANE);
                    if (of(left) != null) assertTrue(k + " on " + z[0], x(of(left)) < -Stage.LANE);
                    assertEquals("drawn or counted", 2, things.count + things.more[0] + things.more[1] + things.more[2] + things.more[3]);
                }
            }
        }
    }

    @Test
    public void whatIsFartherIsDrawnFarther() {
        AroundThing near = m.add(Kind.PERSON, 0, 3.5, Lane.OWN);
        AroundThing far = m.add(Kind.CAR, 0, 12, Lane.OWN);
        AroundThing behind = m.add(Kind.CAR, 0, -5, Lane.OWN);
        draw();
        assertTrue(y(of(far)) < y(of(near)));
        assertTrue(y(of(near)) < -Stage.CAR_LONG);
        assertTrue(y(of(behind)) > Stage.CAR_LONG);
        assertEquals("all to one scale", of(far).halfW, of(behind).halfW, 0);
    }

    /** What is near stands where it is, and has its true size. */
    @Test
    public void nearTheCarAllIsTrueToScale() {
        AroundThing car = m.add(Kind.CAR, 0.2, 5, Lane.OWN);
        AroundThing beside = m.add(Kind.MOTORCYCLE, -2.4, 0, Lane.LEFT);
        draw();
        assertEquals(0.2f, x(of(car)), 0.05f);
        assertEquals("its near end counts", -5 + car.along / 2, y(of(car)) + of(car).halfL, 0.1f);
        assertEquals("as wide as it is", car.wide / 2, of(car).halfW, 0);
        assertEquals(-2.4f, x(of(beside)), 0.05f);
        assertEquals(0, y(of(beside)), 0.05f);
    }

    /** The whole street, on every surface: nothing hides something else, the own car or itself, and nothing is lost. */
    @Test
    public void aFullStreetIsDrawnOrCounted() {
        Random r = new Random(4);
        Kind[] kinds = {Kind.CAR, Kind.BUS, Kind.TRUCK, Kind.THREE_WHEELER, Kind.MOTORCYCLE, Kind.PERSON, Kind.COW};
        for (int round = 0; round < 400; round++) {
            int[] z = SIZES[round % SIZES.length];
            stage = new Stage(z[0], z[1], 18, z[2] == 1, Stage.Scale.values()[round % 2]);
            Metres street = new Metres();
            int n = r.nextInt(40);
            for (int i = 0; i < n; i++) {
                double x = r.nextDouble() * 16 - 8;
                double y = r.nextDouble() * 40 - 20;
                Lane lane = r.nextInt(5) == 0 ? Lane.UNCLEAR : Math.abs(x) < 1.85 ? Lane.OWN : x < 0 ? x < -5 ? Lane.FAR_LEFT : Lane.LEFT : x > 5 ? Lane.FAR_RIGHT : Lane.RIGHT;
                AroundThing t = street.add(kinds[r.nextInt(kinds.length)], x, y, lane);
                t.way = r.nextInt(4) == 0 ? Way.ONCOMING : Way.SAME;
            }
            Placed p = new Placed();
            p.update(street.state(), stage, now);
            int counted = 0;
            for (int c : p.more) counted += c;
            assertEquals("round " + round, n, p.count + counted);
            for (int i = 0; i < p.count; i++) {
                Things.Thing a = p.all[i];
                String who = "round " + round + " " + a.kind + " " + a.lane;
                float near = Math.max(stage.leastY, Math.min(stage.most, a.y - a.halfL));
                assertTrue(who + " some of it is on the surface", stage.eye.x(a.x + a.halfW, near, 0) > 0 && stage.eye.x(a.x - a.halfW, near, 0) < stage.width);
                // The end near us of what is ahead, and that near the car of what is behind.
                assertTrue(who + " can be seen", a.y > 0 ? a.y - a.halfL < stage.most + 0.1f : a.y + a.halfL > stage.leastY - 0.1f);
                // Who has no body of metal around him keeps his place, and is drawn in front of everything.
                if (a.kind.vulnerable) continue;
                assertFalse(who + " on the own car", Math.abs(a.x) < Stage.CAR_WIDE + a.halfW - 0.05f && Math.abs(a.y) < Stage.CAR_LONG + a.halfL - 0.05f);
                for (int k = 0; k < i; k++) {
                    Things.Thing b = p.all[k];
                    if (b.kind.vulnerable) continue;
                    // At the edges they may touch.
                    float wide = a.halfW + b.halfW - Math.abs(a.x - b.x);
                    float along = a.halfL + b.halfL - Math.abs(a.y - b.y);
                    assertTrue(who + " on " + b.kind + " " + wide + " " + along, wide < 0.23f * (a.halfW + b.halfW) || along < 0.15f * (a.halfL + b.halfL));
                }
            }
            for (AroundThing t : street.all) if (t.kind.vulnerable) assertTrue("round " + round + " " + t.kind + " is never only counted", n > p.all.length || drawn(p, t.id));
        }
    }

    private static boolean drawn(Placed p, int id) {
        for (int i = 0; i < p.count; i++) if (p.all[i].id == id) return true;
        return false;
    }

    /** Two vehicles that seem to be in each other go apart a little, but not into the own lane. */
    @Test
    public void twoVehiclesInOnePlaceArePushedApart() {
        for (Kind k : new Kind[]{Kind.CAR, Kind.THREE_WHEELER, Kind.VAN}) {
            m.all.clear();
            AroundThing a = m.add(k, 3.2, 6, Lane.RIGHT);
            AroundThing b = m.add(Kind.CAR, 3, 8.6, Lane.RIGHT);
            AroundThing cycle = m.add(Kind.MOTORCYCLE, 3.1, 6.5, Lane.RIGHT);
            draw();
            Things.Thing one = of(a);
            Things.Thing two = of(b);
            assertTrue(k.name(), one.halfL + two.halfL - Math.abs(one.y - two.y) < 0.15f * (one.halfL + two.halfL)
                    || one.halfW + two.halfW - Math.abs(one.x - two.x) < 0.23f * (one.halfW + two.halfW));
            assertTrue("still beside the own lane", one.x > Stage.LANE && two.x > Stage.LANE);
            assertEquals("who rides between them stays where he is", 3.1f, of(cycle).x, 0.3f);
        }
    }

    /** An end that was never seen is said to the drawing, and when it is seen it comes slowly. */
    @Test
    public void anOpenEndClosesSlowly() {
        AroundThing t = m.add(Kind.BUS, -3.4, 2, Lane.LEFT);
        t.openFront = true;
        draw();
        assertTrue(of(t).openFront && !of(t).openRear && of(t).closed == 1);
        t.openFront = false;
        now += 100;
        draw();
        assertTrue(!of(t).openFront && of(t).wasFront && of(t).closed < 1 && things.moving);
        now += 1000;
        draw();
        draw();
        assertEquals(1, of(t).closed, 0);
        assertFalse(things.moving);
    }

    /** Never only a number, whatever stands around it. */
    @Test
    public void anAlertIsAlwaysDrawn() {
        for (int i = 0; i < 30; i++) m.add(Kind.CAR, 0, 5 + i * 0.4, Lane.OWN);
        AroundThing person = m.add(Kind.PERSON, 0.3, 14, Lane.OWN);
        m.mark(Place.FRONT, person, 7, AlertLevel.DANGER);
        draw();
        assertEquals(AlertLevel.DANGER, of(person).level);
        assertEquals("not paler", 1, of(person).tone, 0);
        assertTrue(things.more[Place.FRONT.ordinal()] > 10);
        assertEquals("the others are", 1, things.light.others, 0);
    }

    @Test
    public void oneThingInTwoPicturesIsOneFigure() {
        AroundThing t = m.add(Kind.CAR, 3.4, 3, Lane.RIGHT);
        m.mark(Place.FRONT, t, 5, AlertLevel.NONE).mark(Place.RIGHT, t, 9, AlertLevel.WARNING);
        draw();
        assertEquals(1, things.count);
        assertEquals("the worse of both", AlertLevel.WARNING, things.all[0].level);
    }

    /** A real thing is never dropped because its place is not known. */
    @Test
    public void aMarkWithoutAPlaceIsDrawnAtItsSide() {
        for (Place p : CarState.SIDES) {
            Metres one = new Metres();
            Cars.add(one.scenes[p.ordinal()], 3, Kind.PERSON, 0.45f, 0.3f, 0.55f, 0.9f);
            Placed drawn = new Placed();
            drawn.update(one.state(), stage, now);
            assertEquals(p.name(), 1, drawn.count);
            Things.Thing t = drawn.all[0];
            assertTrue(p.name(), t.soft && t.lane == Lane.UNCLEAR && t.turn == 0);
            assertEquals(p, t.place);
            switch (p) {
                case FRONT: assertTrue(y(t) < -Stage.CAR_LONG); break;
                case REAR: assertTrue(y(t) > Stage.CAR_LONG); break;
                case LEFT: assertTrue(x(t) < -Stage.CAR_WIDE); break;
                default: assertTrue(x(t) > Stage.CAR_WIDE); break;
            }
        }
    }

    /** The recorder has no camera above, but another one may be set up beside it. */
    @Test
    public void aCameraWithoutMeasuresKeepsItsThings() {
        AroundThing t = m.add(Kind.CAR, 0, 8, Lane.OWN);
        t.mark(Place.FRONT, 4);
        CarState s = m.state();
        java.util.List<CarState.Camera> all = new java.util.ArrayList<>(s.cameras);
        all.add(Cars.live(Place.FRONT, Cars.add(new Scene(), 4, Kind.DOG, 0.1f, 0.4f, 0.2f, 0.6f)));
        things.update(new CarState(all, CarState.Say.NOTHING, null, m, 0), stage, now);
        assertEquals("the number 4 of another camera is another thing", 2, things.count);
    }

    /** As without metres: the words of the alert still stand there, but the answers come too late for all other marks. */
    @Test
    public void onASideThatIsTooSlowOnlyTheThingOfTheAlertStands() {
        Scene scene = Cars.add(new Scene(), 1, Kind.CAR, 0.1f, 0.3f, 0.3f, 0.5f);
        Cars.add(scene, 2, Kind.PERSON, 0.6f, 0.3f, 0.8f, 0.9f);
        scene.levels[1] = AlertLevel.WARNING;
        CarState s = new CarState(java.util.Collections.singletonList(new CarState.Camera("rec:rear", Place.REAR, true, Watch.NOT, scene,
                true, AlertLevel.WARNING, false, true)), CarState.Say.NOTHING, null, m, 0);
        things.update(s, stage, 0);
        assertEquals(1, things.count);
        assertEquals(Kind.PERSON, things.all[0].kind);
    }

    @Test
    public void onlyARealOncomingVehicleIsTurnedRound() {
        AroundThing t = m.add(Kind.CAR, 3.4, 9, Lane.RIGHT);
        t.way = Way.ONCOMING;
        draw();
        assertEquals("its front looks at us", 180, of(t).turn);
        t.confirmed = false;
        draw();
        assertEquals("seen once", 0, of(t).turn);
        t.confirmed = true;
        m.side = Traffic.UNKNOWN;
        draw();
        assertEquals("nobody knows on which side one drives", 0, of(t).turn);
        m.side = Traffic.LEFT_HAND;
        m.stands = false;
        draw();
        assertEquals("wrong too often while the own car drives", 0, of(t).turn);
    }

    /** The ring on the ground says where he is; only his sign may lean away. */
    @Test
    public void whoStandsUprightHasHisRingAtTheTrueDistance() {
        for (Stage.Scale scale : Stage.Scale.values()) {
            stage = new Stage(520, 392, 18, true, scale);
            for (Kind k : new Kind[]{Kind.PERSON, Kind.DOG, Kind.COW}) {
                for (double y : new double[]{4.2, -4.2, -3.4}) {
                    if (y > 0 && scale == Stage.Scale.BACK) continue;
                    m.all.clear();
                    AroundThing t = m.add(k, 0.3, y, Lane.OWN);
                    draw();
                    assertEquals(scale + " " + k + " " + y, -y, y(of(t)), 0.12f);
                }
            }
        }
    }

    /** The patch is as wide as the doubt, never narrower than the usual error of any place. */
    @Test
    public void thePatchShowsTheRealDoubt() {
        AroundThing t = m.add(Kind.CAR, 0, 6, Lane.OWN);
        t.exact = false;
        draw();
        assertTrue(of(t).patchX - of(t).halfW > 0.69f && of(t).patchY - of(t).halfL > 0.69f);
        t.errorAside = 1.5f;
        t.errorAlong = 2.5f;
        now += 50;
        draw();
        assertTrue("not with a jump", things.moving && of(t).patchY - of(t).halfL < 2);
        for (int i = 0; i < 60; i++) {
            now += 100;
            draw();
        }
        assertEquals(1.5f, of(t).patchX - of(t).halfW, 0.05f);
        assertEquals(2.5f, of(t).patchY - of(t).halfL, 0.05f);
        assertFalse(things.moving);
    }

    @Test
    public void whatNobodySeesNowIsOnlyExpected() {
        AroundThing t = m.add(Kind.CAR, 0, 6, Lane.OWN);
        t.state = AroundThing.State.CARRIED;
        t.ageMs = 900;
        draw();
        assertTrue(of(t).carried && !of(t).soft);
        assertTrue(of(t).strength < 1);
        m.mark(Place.FRONT, t, 3, AlertLevel.WARNING);
        draw();
        assertFalse("an alert is never pale", of(t).carried);
    }

    /** The place of an unclear lane is a patch over both lanes; before a moment has passed it says nothing. */
    @Test
    public void anUnclearLaneIsShownOnlyWhenItStaysAndTheCarDrives() {
        AroundThing t = m.add(Kind.MOTORCYCLE, 1.9, 6, Lane.UNCLEAR);
        m.stands = false;
        draw();
        assertFalse(of(t).doubt);
        now += 1500;
        draw();
        assertTrue(of(t).doubt && of(t).patchX - of(t).halfW > 1.5f);
        m.stands = true;
        draw();
        assertFalse("in a queue it helps nobody", of(t).doubt);
    }

    @Test
    public void theOwnLaneIsBrighterThanTheOthers() {
        AroundThing own = m.add(Kind.CAR, 0, 6, Lane.OWN);
        AroundThing next = m.add(Kind.CAR, 3.4, 6, Lane.RIGHT);
        AroundThing far = m.add(Kind.CAR, -6, 6, Lane.FAR_LEFT);
        AroundThing old = m.add(Kind.CAR, 0, -6, Lane.OWN);
        old.state = AroundThing.State.CARRIED;
        old.ageMs = 1400;
        draw();
        assertTrue(of(own).tone > of(next).tone && of(next).tone > of(far).tone);
        assertTrue("it fades", of(old).strength < 1);
        assertTrue("but it can be seen", of(old).strength >= 0.4f);
    }

    @Test
    public void itMovesSmoothlyAndThenRests() {
        AroundThing t = m.add(Kind.CAR, 0, 8, Lane.OWN);
        draw();
        float from = y(of(t));
        assertFalse(things.moving);
        t.y = 5;
        now += 50;
        draw();
        float on = y(of(t));
        assertTrue(things.moving && on > from);
        for (int i = 0; i < 30; i++) {
            now += 50;
            draw();
            assertTrue("never back", y(of(t)) >= on);
            on = y(of(t));
        }
        assertFalse("nothing changes, so nothing is drawn again", things.moving);
        m.all.clear();
        draw();
        assertNull(of(t));
    }

    /** Two that change their distances a little keep their places. */
    @Test
    public void theOrderDoesNotFlicker() {
        AroundThing a = m.add(Kind.MOTORCYCLE, -0.6, 6, Lane.OWN);
        AroundThing b = m.add(Kind.MOTORCYCLE, 0.6, 6.1, Lane.OWN);
        draw();
        float x = of(a).toX;
        for (int i = 0; i < 20; i++) {
            a.y = 6 + (i % 2) * 0.3f;
            now += 100;
            draw();
            assertEquals(x, of(a).toX, 0.04f);
            assertTrue(of(a).x < of(b).x);
        }
    }

    /** What is seen now must not need memory for each picture. */
    @Test
    public void whatHasGoneLeavesRoom() {
        for (int i = 0; i < 200; i++) {
            m.all.clear();
            for (int k = 0; k < 20; k++) m.add(Kind.PERSON, k - 10, 7 + k % 3, k == 10 ? Lane.OWN : Lane.UNCLEAR).id = i * 20 + k;
            now += 100;
            draw();
            assertTrue(things.count >= 5 && things.count <= things.all.length);
        }
    }

    /** Ahead it must not look as if the own lane had one less in it. */
    @Test
    public void whatCouldBeInTheOwnLaneAheadIsNotSaidToBeBesideIt() {
        AroundThing ahead = m.add(Kind.CAR, 2.2, 6, Lane.RIGHT);
        AroundThing behind = m.add(Kind.CAR, 2.2, -6, Lane.RIGHT);
        ahead.ownPossible = behind.ownPossible = true;
        draw();
        assertEquals(Lane.UNCLEAR, of(ahead).lane);
        assertEquals(Lane.RIGHT, of(behind).lane);
        ahead.ownPossible = false;
        draw();
        assertEquals(Lane.RIGHT, of(ahead).lane);
    }

    /** What stands only seems to move, because each look puts it a little elsewhere. */
    @Test
    public void whatStandsIsMovedSlowlyButNotWithAnAlert() {
        AroundThing t = m.add(Kind.CAR, 0, 9, Lane.OWN);
        float[] way = new float[3];
        for (int i = 0; i < 3; i++) {
            t.calm = i > 0;
            t.y = 9;
            if (i == 2) m.mark(Place.FRONT, t, 5, AlertLevel.WARNING);
            now += 5000;
            draw();
            now += 5000;
            draw();
            float from = of(t).y;
            t.y = 7;
            now += 120;
            draw();
            way[i] = (of(t).y - from) / (of(t).toY - from);
        }
        assertEquals(0.63f, way[0], 0.02f);
        assertEquals(0.16f, way[1], 0.02f);
        assertEquals("an alert is where it is", way[0], way[2], 0.02f);
    }

    @Test
    public void theBrightnessChangesSlowlyAndAnAlertIsBrightAtOnce() {
        AroundThing t = m.add(Kind.CAR, 3.4, 6, Lane.RIGHT);
        draw();
        float from = of(t).tone;
        t.lane = Lane.FAR_RIGHT;
        now += 100;
        draw();
        float on = of(t).tone;
        assertTrue(from + " " + on, on < from && on > from - 0.1f);
        assertTrue("so it is drawn again", things.moving);
        for (int i = 0; i < 30; i++) {
            now += 100;
            draw();
        }
        assertTrue(of(t).tone < on);
        assertFalse(things.moving);
        m.mark(Place.RIGHT, t, 5, AlertLevel.WARNING);
        now += 20;
        draw();
        assertEquals(1, of(t).tone, 0);
    }

    /** A box alone never says that something stands across, and neither does a sideways speed for a moment. */
    @Test
    public void onlyWhatDrivesAcrossIsTurnedAndToItsSide() {
        AroundThing t = m.add(Kind.CAR, 0, 9, Lane.OWN);
        t.way = Way.CROSSING;
        draw();
        assertEquals(0, of(t).turn, 0);
        t.across = true;
        t.heading = 90;
        draw();
        assertEquals("to the right", 90, of(t).turn, 0);
        float wide = of(t).halfW;
        assertTrue(wide > of(t).halfL);
        t.heading = -90;
        draw();
        assertEquals("to the left", 270, of(t).turn, 0);
        assertEquals(wide, of(t).halfW, 0.01f);
    }

    @Test
    public void aLongVehicleWithoutANameIsLongButHasNoName() {
        AroundThing t = m.add(Kind.VEHICLE, -3.4, 0, Lane.LEFT);
        draw();
        assertEquals(Form.CAR, of(t).form);
        float before = of(t).halfL;
        t.wide = 2.5f;
        t.along = 11;
        draw();
        assertEquals(Form.LONG, of(t).form);
        assertTrue("longer", of(t).halfL > before);
        t.along = 2.1f;
        draw();
        assertEquals("perhaps a two-wheeler", Form.TWO, of(t).form);
    }

    // --- Marks of a picture without places in metres

    private Things.Thing one(Place p, float left, float top, float right, float bottom) {
        Placed t = new Placed();
        t.update(Cars.state(Cars.live(p, Cars.add(new Scene(), 1, Kind.PERSON, left, top, right, bottom))), stage, 0);
        assertEquals(1, t.count);
        return t.all[0];
    }

    @Test
    public void theRightEdgeOfThePicture() {
        assertTrue("front: right of the car", x(one(Place.FRONT, 0.8f, 0.4f, 0.9f, 0.6f)) > 1);
        assertTrue("rear: also right, as in a mirror", x(one(Place.REAR, 0.8f, 0.4f, 0.9f, 0.6f)) > 1);
        assertTrue("left: towards the front", y(one(Place.LEFT, 0.8f, 0.4f, 0.9f, 0.6f)) < y(one(Place.LEFT, 0.1f, 0.4f, 0.2f, 0.6f)) - 1);
        assertTrue("right: towards the rear", y(one(Place.RIGHT, 0.8f, 0.4f, 0.9f, 0.6f)) > y(one(Place.RIGHT, 0.1f, 0.4f, 0.2f, 0.6f)) + 1);
        assertTrue("from above: right", x(one(Place.TOP, 0.8f, 0.4f, 0.9f, 0.6f)) > Stage.CAR_WIDE);
        assertTrue("from above: before the car", y(one(Place.TOP, 0.45f, 0, 0.55f, 0.1f)) < -Stage.CAR_LONG);
    }

    @Test
    public void bigOrLowIsNear() {
        float far = Things.near(Kind.PERSON, 0.4f, 0.3f, 0.45f, 0.4f);
        float low = Things.near(Kind.PERSON, 0.4f, 0.85f, 0.45f, 0.95f);
        float big = Things.near(Kind.PERSON, 0.4f, 0, 0.6f, 0.55f);
        assertTrue(far < 0.3f && low > 0.8f && big > 0.9f);
        assertTrue("a cat is small, also right at the car",
                Things.near(Kind.CAT, 0.4f, 0.2f, 0.5f, 0.4f) > Things.near(Kind.CAR, 0.4f, 0.2f, 0.5f, 0.4f));
        assertTrue(x(one(Place.LEFT, 0.4f, 0.1f, 0.6f, 0.95f)) > x(one(Place.LEFT, 0.4f, 0.3f, 0.45f, 0.4f)) + 1);
    }

    @Test
    public void withoutMetresAMarkGoesAtOnce() {
        Scene scene = Cars.add(new Scene(), 1, Kind.CAR, 0.1f, 0.3f, 0.3f, 0.5f);
        things.update(Cars.state(Cars.live(Place.REAR, scene)), stage, 0);
        assertTrue(things.count == 1 && things.all[0].soft);
        things.update(Cars.state(Cars.dark(Place.REAR)), stage, 10);
        assertEquals("a camera without a picture", 0, things.count);
        things.update(Cars.state(Cars.live(Place.REAR, scene), Cars.live(Place.FRONT, scene)), stage, 20);
        assertEquals("the same number of two cameras is not the same thing", 2, things.count);
        scene.count = 0;
        things.update(Cars.state(Cars.live(Place.REAR, scene)), stage, 30);
        assertEquals(0, things.count);
    }

    @Test
    public void theOwnCarInAViewFromAboveIsNoOtherVehicle() {
        Scene scene = Cars.add(new Scene(), 1, Kind.CAR, 0.42f, 0.3f, 0.58f, 0.7f);
        things.update(Cars.state(Cars.live(Place.TOP, scene)), stage, 0);
        assertEquals(0, things.count);
        Cars.add(scene, 2, Kind.CAR, 0.75f, 0.3f, 0.9f, 0.7f);
        Cars.add(scene, 3, Kind.PERSON, 0.1f, 0.4f, 0.2f, 0.6f);
        things.update(Cars.state(Cars.live(Place.TOP, scene)), stage, 10);
        assertEquals("a car beside it, and a person", 2, things.count);
    }

    @Test
    public void theSignsForMoreStandInsideAndApart() {
        for (int[] z : SIZES) {
            for (Stage.Scale scale : Stage.Scale.values()) {
                stage = new Stage(z[0], z[1], 18, true, scale);
                for (Place p : CarState.SIDES) {
                    Scene scene = new Scene();
                    for (int i = 0; i < 12; i++) Cars.add(scene, i, Kind.CAR, 0.45f, 0.3f, 0.55f, 0.6f);
                    m.scenes[p.ordinal()] = scene;
                }
                Placed t = new Placed();
                t.update(m.state(), stage, 0);
                float[] spots = new float[8];
                Quiet pen = new Quiet() {
                    @Override
                    public void text(String text, float left, float middle, float size, int color) {
                        if (!text.startsWith("+")) return;
                        spots[2 * moreSigns] = left;
                        spots[2 * moreSigns++ + 1] = middle;
                    }
                };
                moreSigns = 0;
                new CarDrawing(CarDrawingTest.TEXTS, new Figures(SvgPen::make, Runnable::run, () -> { })).live(pen, stage, m.state(), t, new Ring());
                assertEquals(z[0] + " " + scale, 4, moreSigns);
                for (Place p : CarState.SIDES) {
                    int at = p.ordinal();
                    String who = z[0] + " " + scale + " " + p;
                    assertTrue(who, t.more[at] >= 3);
                    assertTrue(who, spots[2 * at] > 0 && spots[2 * at] < z[0] && spots[2 * at + 1] > 9 && spots[2 * at + 1] < stage.bottom);
                    for (int o = 0; o < at; o++) {
                        assertTrue(who + " on " + o, Math.abs(spots[2 * o] - spots[2 * at]) > 18 || Math.abs(spots[2 * o + 1] - spots[2 * at + 1]) > 18);
                    }
                }
            }
        }
    }
}
