/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static com.hadesvault.radar.car.Cars.add;
import static com.hadesvault.radar.car.Cars.live;
import static com.hadesvault.radar.car.Cars.state;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.Watch;
import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

/** Where a box in a picture is drawn around the car. */
public class ThingsTest {
    private final Stage stage = new Stage(540, 487, 18, true);
    private final Things things = new Things();
    private final Scene scene = new Scene();

    private Things.Thing one(Place p, float left, float top, float right, float bottom) {
        Scene s = add(new Scene(), 1, Kind.PERSON, left, top, right, bottom);
        Things t = new Things();
        t.update(state(live(p, s)), stage, 0);
        assertEquals(1, t.count);
        return t.all[0];
    }

    @Test
    public void theRightEdgeOfThePicture() {
        float l = 0.8f;
        float r = 0.9f;
        assertTrue("front: right of the car", one(Place.FRONT, l, 0.4f, r, 0.6f).x > 20);
        assertTrue("rear: also right, as in a mirror", one(Place.REAR, l, 0.4f, r, 0.6f).x > 20);
        assertTrue("left: towards the front", one(Place.LEFT, l, 0.4f, r, 0.6f).y < Stage.lensY(Place.LEFT) - 20);
        assertTrue("right: towards the rear", one(Place.RIGHT, l, 0.4f, r, 0.6f).y > Stage.lensY(Place.RIGHT) + 20);
        assertTrue("from above: right", one(Place.TOP, l, 0.4f, r, 0.6f).x > Stage.CAR_SIDE);
    }

    @Test
    public void eachSideKeepsItsThings() {
        assertTrue(one(Place.FRONT, 0.4f, 0.4f, 0.5f, 0.6f).y < -Stage.CAR_END);
        assertTrue(one(Place.REAR, 0.4f, 0.4f, 0.5f, 0.6f).y > Stage.CAR_END);
        assertTrue(one(Place.LEFT, 0.4f, 0.4f, 0.5f, 0.6f).x < -Stage.CAR_SIDE);
        assertTrue(one(Place.RIGHT, 0.4f, 0.4f, 0.5f, 0.6f).x > Stage.CAR_SIDE);
        assertTrue("from above: before the car", one(Place.TOP, 0.45f, 0, 0.55f, 0.1f).y < -Stage.CAR_END);
    }

    @Test
    public void bigOrLowIsNear() {
        float far = Things.near(Kind.PERSON, 0.4f, 0.3f, 0.45f, 0.4f);
        float low = Things.near(Kind.PERSON, 0.4f, 0.85f, 0.45f, 0.95f);
        float big = Things.near(Kind.PERSON, 0.4f, 0, 0.6f, 0.55f);
        assertTrue(far < 0.3f && low > 0.8f && big > 0.9f);
        assertTrue("a cat is small, also right at the car",
                Things.near(Kind.CAT, 0.4f, 0.2f, 0.5f, 0.4f) > Things.near(Kind.CAR, 0.4f, 0.2f, 0.5f, 0.4f));
        assertTrue(one(Place.LEFT, 0.4f, 0.1f, 0.6f, 0.95f).x > one(Place.LEFT, 0.4f, 0.3f, 0.45f, 0.4f).x + 50);
    }

    @Test
    public void theFirstSightIsAtOnceAndThenItMovesSmoothly() {
        add(scene, 7, Kind.PERSON, 0.1f, 0.3f, 0.2f, 0.5f);
        CarState s = state(live(Place.REAR, scene));
        things.update(s, stage, 1000);
        assertFalse(things.moving);
        float from = things.all[0].x;
        scene.count = 0;
        add(scene, 7, Kind.PERSON, 0.8f, 0.3f, 0.9f, 0.5f);
        things.update(s, stage, 1100);
        float between = things.all[0].x;
        assertTrue(things.moving);
        assertTrue(between > from);
        for (int i = 0; i < 30; i++) things.update(s, stage, 1200 + i * 100);
        assertFalse("and rests again", things.moving);
        assertTrue(things.all[0].x > between);
        scene.count = 0;
        add(scene, 8, Kind.PERSON, 0.1f, 0.3f, 0.2f, 0.5f);
        things.update(s, stage, 4300);
        assertEquals("another one does not come from the old place", from, things.all[0].x, 0.1);
        assertEquals(1, things.count);
    }

    @Test
    public void goneAtOnce() {
        add(scene, 1, Kind.CAR, 0.1f, 0.3f, 0.3f, 0.5f);
        things.update(state(live(Place.REAR, scene)), stage, 0);
        assertEquals(1, things.count);
        things.update(state(Cars.dark(Place.REAR)), stage, 10);
        assertEquals("a camera without a picture", 0, things.count);
        things.update(state(live(Place.REAR, scene)), stage, 20);
        scene.count = 0;
        things.update(state(live(Place.REAR, scene)), stage, 30);
        assertEquals(0, things.count);
    }

    /** The words of the alert still stand there, but the answers come too late for all other marks. */
    @Test
    public void onASideThatIsTooSlowOnlyTheThingOfTheAlertStands() {
        add(scene, 1, Kind.CAR, 0.1f, 0.3f, 0.3f, 0.5f);
        add(scene, 2, Kind.PERSON, 0.6f, 0.3f, 0.8f, 0.9f);
        scene.levels[1] = AlertLevel.WARNING;
        CarState s = state(new CarState.Camera("rec:rear", Place.REAR, true, Watch.NOT, scene, true, AlertLevel.WARNING, false));
        things.update(s, stage, 0);
        assertEquals(1, things.count);
        assertEquals(Kind.PERSON, things.all[0].kind);
        scene.levels[1] = AlertLevel.NONE;
        things.update(s, stage, 10);
        assertEquals("with the alert it goes too", 0, things.count);
    }

    @Test
    public void theSameNumberFromTwoCamerasIsNotTheSameThing() {
        add(scene, 1, Kind.CAR, 0.4f, 0.3f, 0.6f, 0.5f);
        CarState s = state(live(Place.REAR, scene), live(Place.FRONT, scene));
        things.update(s, stage, 0);
        things.update(s, stage, 100);
        assertEquals(2, things.count);
        assertFalse(things.moving);
    }

    @Test
    public void aFullStreetStaysInsideAndIsLimited() {
        for (int i = 0; i < 12; i++) {
            Kind k = Kind.values()[i];
            add(scene, i, k, (i % 6) * 0.15f, 0.2f, (i % 6) * 0.15f + 0.1f + (i % 3) * 0.05f, 0.3f + i * 0.05f);
        }
        CarState s = state(live(Place.FRONT, scene), live(Place.REAR, scene), live(Place.LEFT, scene),
                live(Place.RIGHT, scene), live(Place.TOP, scene));
        for (int[] z : StageTest.SIZES) {
            if (z[0] < 200 || z[1] < 160) continue;
            Stage small = new Stage(z[0], z[1], 18, true);
            things.update(s, small, 0);
            assertEquals(z[0] + "x" + z[1], small.little ? 4 * 2 + 4 : 4 * Things.LIMIT + 2 * Things.LIMIT, things.count);
            for (int i = 0; i < things.count; i++) {
                Things.Thing t = things.all[i];
                String what = z[0] + "x" + z[1] + " " + t.place + " " + t.kind;
                assertTrue(what, t.left() >= small.left && t.x + t.halfW <= small.right);
                assertTrue(what, t.top() >= small.top && t.y + t.halfH <= small.bottom);
            }
            // Others can come and go while the list is full.
            for (int i = 0; i < scene.count; i++) scene.ids[i] += 3;
        }
    }

    @Test
    public void twoAtTheSamePlaceStandSideBySide() {
        add(scene, 1, Kind.PERSON, 0.45f, 0.3f, 0.55f, 0.6f);
        add(scene, 2, Kind.PERSON, 0.46f, 0.3f, 0.56f, 0.6f);
        things.update(state(live(Place.FRONT, scene)), stage, 0);
        Things.Thing a = things.all[0];
        Things.Thing b = things.all[1];
        assertTrue(Math.abs(a.x - b.x) >= a.halfW + b.halfW);
    }

    private static Scene urgent(Scene s, int id, Kind kind, AlertLevel level, float left, float top, float right, float bottom) {
        add(s, id, kind, left, top, right, bottom).levels[s.count - 1] = level;
        return s;
    }

    @Test
    public void anUrgentThingGetsItsPlaceAndTheOlderOneMovesAside() {
        for (int[] z : new int[][]{{256, 487}, {256, 423}, {540, 423}}) {
            Stage card = new Stage(z[0], z[1], 18, true);
            Things t = new Things();
            add(scene, 1, Kind.CAR, 0.3f, 0.3f, 0.62f, 0.6f);
            CarState s = state(live(Place.REAR, scene));
            for (int i = 0; i < 5; i++) t.update(s, card, i * 100);
            scene.count = 0;
            urgent(scene, 2, Kind.PERSON, AlertLevel.DANGER, 0.44f, 0.3f, 0.54f, 0.7f);
            add(scene, 1, Kind.CAR, 0.3f, 0.3f, 0.62f, 0.6f);
            t.update(s, card, 600);
            assertEquals(Kind.PERSON, t.all[0].kind);
            assertTrue("behind the car, not beside its way: " + t.all[0].x, Math.abs(t.all[0].x) < 20);
            for (int i = 0; i < 30; i++) t.update(s, card, 700 + i * 100);
            assertTrue("it stays there", Math.abs(t.all[0].x) < 20);
            assertEquals(2, t.count);
            scene.count = 0;
        }
    }

    @Test
    public void theMostUrgentOfAllCamerasOfASideIsDrawn() {
        for (int i = 0; i < 3; i++) add(scene, i, Kind.CAR, i * 0.3f, 0.3f, i * 0.3f + 0.2f, 0.6f);
        Scene other = urgent(new Scene(), 1, Kind.PERSON, AlertLevel.DANGER, 0.45f, 0.3f, 0.55f, 0.6f);
        CarState.Camera second = new CarState.Camera("part:1", Place.REAR, true, Watch.YES, other, AlertLevel.DANGER, false);
        for (Stage s : new Stage[]{stage, new Stage(240, 160, 18, true)}) {
            Things t = new Things();
            t.update(state(live(Place.REAR, scene), second), s, 0);
            assertEquals(s.little ? 2 : 3, t.count);
            assertEquals(Kind.PERSON, t.all[0].kind);
            assertEquals("the rest is counted", s.little ? 2 : 1, t.more[Place.REAR.ordinal()]);
            assertEquals(0, t.more[Place.FRONT.ordinal()]);
        }
    }

    @Test
    public void theSignForMoreStandsInsideAndMostlyFree() {
        for (int i = 0; i < 9; i++) add(scene, i, Kind.PERSON, i * 0.1f, 0.3f, i * 0.1f + 0.08f, 0.6f);
        for (int[] z : new int[][]{{540, 423}, {256, 487}, {240, 160}}) {
            Stage s = new Stage(z[0], z[1], 18, true);
            things.update(state(live(Place.FRONT, scene), live(Place.REAR, scene), live(Place.LEFT, scene),
                    live(Place.RIGHT, scene)), s, 0);
            float size = Things.moreSize(s);
            for (Place p : CarState.SIDES) {
                int at = p.ordinal();
                assertTrue(things.more[at] >= 3);
                assertTrue(things.moreX[at] >= s.left && things.moreX[at] + size <= s.right);
                assertTrue(things.moreY[at] >= s.top && things.moreY[at] + size <= s.bottom);
                for (int o = 0; o < at; o++) {
                    assertTrue(z[0] + " two signs on each other: " + p, Math.abs(things.moreX[o] - things.moreX[at]) >= size
                            || Math.abs(things.moreY[o] - things.moreY[at]) >= size);
                }
            }
        }
        things.update(state(live(Place.FRONT, new Scene())), stage, 10);
        assertEquals(0, things.more[Place.FRONT.ordinal()]);
    }

    @Test
    public void theOwnCarInAViewFromAboveIsNoOtherVehicle() {
        add(scene, 1, Kind.CAR, 0.42f, 0.3f, 0.58f, 0.7f);
        things.update(state(live(Place.TOP, scene)), stage, 0);
        assertEquals(0, things.count);
        assertEquals(0, things.more[Place.TOP.ordinal()]);
        add(scene, 2, Kind.CAR, 0.65f, 0.3f, 0.8f, 0.7f);
        add(scene, 3, Kind.PERSON, 0.45f, 0.4f, 0.55f, 0.6f);
        things.update(state(live(Place.TOP, scene)), stage, 10);
        assertEquals("a car beside it, and a person anywhere", 2, things.count);
        things.update(state(live(Place.REAR, scene)), stage, 20);
        assertEquals("only in the view from above", 3, things.count);
    }

    @Test
    public void aLongVehicleBehindTheCarStandsAcross() {
        add(scene, 1, Kind.CAR, 0.1f, 0.3f, 0.6f, 0.6f);
        add(scene, 2, Kind.CAR, 0.7f, 0.3f, 0.9f, 0.6f);
        things.update(state(live(Place.REAR, scene)), stage, 0);
        assertEquals(90, things.all[0].turn, 0);
        assertEquals(0, things.all[1].turn, 0);
        things.update(state(live(Place.LEFT, scene)), stage, 0);
        assertEquals("beside the car all stand along it", 0, things.all[0].turn, 0);
    }

    @Test
    public void onlyANearThingOrAnAlertHasAWord() {
        assertTrue(one(Place.LEFT, 0.4f, 0.1f, 0.6f, 0.95f).named);
        assertFalse(one(Place.LEFT, 0.4f, 0.3f, 0.45f, 0.4f).named);
        urgent(scene, 1, Kind.PERSON, AlertLevel.NOTICE, 0.4f, 0.3f, 0.45f, 0.4f);
        things.update(state(live(Place.LEFT, scene)), stage, 0);
        assertTrue(things.all[0].named);
    }

    @Test
    public void theWordDoesNotBlinkAtTheBorderOfNear() {
        // Shares of the picture: near is 0.35 + 0.65 * so much.
        float[] low = {0.70f, 0.66f, 0.64f, 0.60f, 0.64f, 0.66f, 0.68f};
        boolean[] word = {true, true, true, false, false, false, true};
        for (int i = 0; i < low.length; i++) {
            scene.count = 0;
            add(scene, 1, Kind.PERSON, 0.45f, low[i] - 0.1f, 0.5f, low[i]);
            things.update(state(live(Place.LEFT, scene)), stage, i * 100);
            assertEquals("step " + i, word[i], things.all[0].named);
        }
    }
}
