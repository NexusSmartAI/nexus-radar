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
    private static final int[][] SIZES = {{540, 423, 1}, {540, 487, 1}, {256, 487, 1}, {256, 423, 1}, {1096, 540, 0}, {914, 514, 0}, {320, 180, 1}, {240, 160, 1}};
    private final Placed things = new Placed();
    private final Metres m = new Metres();
    private Stage stage = new Stage(540, 423, 18, true, true);
    private long now = 1000;

    private void draw() {
        things.update(m.state(), stage, now);
    }

    private Things.Thing of(AroundThing t) {
        for (int i = 0; i < things.count; i++) if (things.all[i].source.isEmpty() && things.all[i].id == t.id) return things.all[i];
        return null;
    }

    @Test
    public void aThingIsDrawnInItsLane() {
        for (int[] z : SIZES) {
            stage = new Stage(z[0], z[1], 18, z[2] == 1, true);
            for (Kind k : new Kind[]{Kind.CAR, Kind.BUS, Kind.MOTORCYCLE, Kind.PERSON}) {
                for (double y : new double[]{-15, -6, 6, 15}) {
                    m.all.clear();
                    // The place is a little wrong, but the lane is known.
                    AroundThing own = m.add(k, 1.7, y, Lane.OWN);
                    draw();
                    Things.Thing t = of(own);
                    assertTrue(k + " on " + z[0], Math.abs(t.x) < Stage.HALF);
                    assertEquals("before is above", y > 0, t.y < 0);
                    m.all.clear();
                    AroundThing right = m.add(k, 2, y, Lane.RIGHT);
                    AroundThing left = m.add(k, -3.4, y, Lane.LEFT);
                    draw();
                    assertTrue(k + " on " + z[0], of(right).x > Stage.HALF);
                    assertTrue(k + " on " + z[0], of(left).x < -Stage.HALF);
                }
            }
        }
    }

    @Test
    public void whatIsFartherIsDrawnFarther() {
        AroundThing near = m.add(Kind.PERSON, 0, 4, Lane.OWN);
        AroundThing far = m.add(Kind.CAR, 0, 12, Lane.OWN);
        AroundThing behind = m.add(Kind.CAR, 0, -5, Lane.OWN);
        draw();
        assertTrue(of(far).y < of(near).y);
        assertTrue(of(near).y < -Stage.CAR_END);
        assertTrue(of(behind).y > Stage.CAR_END);
        assertTrue("a far car is smaller", of(far).scale < of(behind).scale);
    }

    /** The whole street, on every surface: nothing lies on something else, on the own car or outside, and nothing is lost. */
    @Test
    public void aFullStreetIsDrawnOrCounted() {
        Random r = new Random(4);
        Kind[] kinds = {Kind.CAR, Kind.BUS, Kind.TRUCK, Kind.THREE_WHEELER, Kind.MOTORCYCLE, Kind.PERSON, Kind.COW};
        for (int round = 0; round < 400; round++) {
            int[] z = SIZES[round % SIZES.length];
            stage = new Stage(z[0], z[1], 18, z[2] == 1, true);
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
                assertTrue(who, a.left() >= stage.left && a.x + a.halfW <= stage.right && a.top() >= stage.top && a.y + a.halfH <= stage.bottom);
                assertFalse(who + " on the own car", Math.abs(a.x) < Stage.CAR_SIDE + a.halfW - 1 && Math.abs(a.y) < Stage.CAR_END + a.halfH - 2);
                for (int k = 0; k < i; k++) {
                    Things.Thing b = p.all[k];
                    assertFalse(who + " on " + b.kind, Math.abs(a.x - b.x) < a.halfW + b.halfW && Math.abs(a.y - b.y) < a.halfH + b.halfH);
                }
            }
        }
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
            assertTrue(p.name(), t.soft && t.lane == Lane.UNCLEAR && !t.arrow);
            assertEquals(p, t.place);
            switch (p) {
                case FRONT: assertTrue(t.y < -Stage.CAR_END); break;
                case REAR: assertTrue(t.y > Stage.CAR_END); break;
                case LEFT: assertTrue(t.x < -Stage.CAR_SIDE); break;
                default: assertTrue(t.x > Stage.CAR_SIDE); break;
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
    public void onlyARealOncomingVehicleHasAnArrow() {
        AroundThing t = m.add(Kind.CAR, 3.4, 9, Lane.RIGHT);
        t.way = Way.ONCOMING;
        draw();
        assertTrue(of(t).arrow);
        assertEquals("its front looks at us", 180, of(t).turn, 0);
        t.confirmed = false;
        draw();
        assertFalse("seen once", of(t).arrow);
        t.confirmed = true;
        t.state = AroundThing.State.CARRIED;
        draw();
        assertFalse("nobody sees it now", of(t).arrow);
        t.state = AroundThing.State.SEEN;
        t.y = -6;
        draw();
        assertFalse("it has passed", of(t).arrow);
        t.y = 9;
        m.side = Traffic.UNKNOWN;
        draw();
        assertFalse("nobody knows on which side one drives", of(t).arrow);
        assertEquals(0, of(t).turn, 0);
        m.side = Traffic.LEFT_HAND;
        m.stands = false;
        draw();
        assertFalse("wrong too often while the own car drives", of(t).arrow);
        assertEquals(0, of(t).turn, 0);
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
        assertTrue("it fades", of(old).tone < of(next).tone);
        assertTrue("but it can be seen", of(old).tone >= 0.4f);
    }

    @Test
    public void itMovesSmoothlyAndThenRests() {
        AroundThing t = m.add(Kind.CAR, 0, 9, Lane.OWN);
        draw();
        float from = of(t).y;
        assertFalse(things.moving);
        t.y = 5;
        now += 50;
        draw();
        float on = of(t).y;
        assertTrue(things.moving && on > from);
        for (int i = 0; i < 30; i++) {
            now += 50;
            draw();
            assertTrue("never back", of(t).y >= on);
            on = of(t).y;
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
            assertEquals(x, of(a).toX, 1);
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
        AroundThing ahead = m.add(Kind.CAR, 2.2, 8, Lane.RIGHT);
        AroundThing behind = m.add(Kind.CAR, 2.2, -8, Lane.RIGHT);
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
        assertTrue(of(t).tone < 0.6f);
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
        assertTrue(wide > of(t).halfH);
        t.heading = -90;
        draw();
        assertEquals("to the left", 270, of(t).turn, 0);
        assertEquals(wide, of(t).halfW, 0.01f);
    }

    @Test
    public void aLongVehicleWithoutANameIsDrawnAsABus() {
        AroundThing t = m.add(Kind.VEHICLE, -3.4, 0, Lane.LEFT);
        draw();
        assertEquals(Figure.VEHICLE, of(t).figure);
        float before = of(t).halfH;
        t.wide = 2.5f;
        t.along = 11;
        draw();
        assertEquals(Figure.BUS, of(t).figure);
        assertTrue("longer, as far as there is room", of(t).halfH > before);
    }

    @Test
    public void aWordStandsOnlyWhereItSaysMoreThanTheFigure() {
        AroundThing car = m.add(Kind.CAR, -2.2, 0, Lane.LEFT);
        AroundThing vehicle = m.add(Kind.VEHICLE, 2.2, 0, Lane.RIGHT);
        AroundThing person = m.add(Kind.PERSON, 0, 3, Lane.OWN);
        draw();
        assertFalse(of(car).named || of(vehicle).named);
        assertTrue(of(person).named);
        m.mark(Place.LEFT, car, 5, AlertLevel.WARNING);
        draw();
        assertTrue("with an alert always", of(car).named);
    }
}
