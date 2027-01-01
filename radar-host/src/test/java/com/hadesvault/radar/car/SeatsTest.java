/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.around.AroundThing;
import com.hadesvault.radar.core.around.Lane;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

/** The calm drawing: only the own lane and the next one on each side, and nothing jumps or blinks. */
public class SeatsTest {
    private static final long FRAME = 50;
    private final Metres m = new Metres();
    private Placed things = new Placed(new Seats());
    private Stage stage = new Stage(520, 392, 18, true, Stage.Scale.DRIVE);
    private long now = 1000;

    private void draw() {
        things.update(m.state(), stage, now);
        now += FRAME;
    }

    private void draw(long ms) {
        for (long end = now + ms; now < end; ) draw();
    }

    /** The figure of this kind, if it can be seen. */
    private Things.Thing of(Kind k) {
        for (int i = 0; i < things.count; i++) if (things.all[i].kind == k && things.all[i].there > 0.2f) return things.all[i];
        return null;
    }

    private float y(Things.Thing t) {
        return t.y;
    }

    @Test
    public void onlyTheOwnLaneAndTheNextOnesAreShown() {
        m.add(Kind.CAR, 0, 9, Lane.OWN);
        m.add(Kind.VAN, -3.3, 2, Lane.LEFT);
        m.add(Kind.THREE_WHEELER, 3.4, -1, Lane.RIGHT);
        m.add(Kind.BUS, 7, 3, Lane.FAR_RIGHT);
        m.add(Kind.TRUCK, -7, 3, Lane.FAR_LEFT);
        m.add(Kind.PERSON, -3.6, 8, Lane.ROADSIDE);
        draw(2000);
        assertNotNull(of(Kind.CAR));
        assertNotNull(of(Kind.VAN));
        assertNotNull(of(Kind.THREE_WHEELER));
        assertNotNull("the edge of the road is next to the car", of(Kind.PERSON));
        assertNull(of(Kind.BUS));
        assertNull(of(Kind.TRUCK));
        for (int c : things.more) assertEquals("nor counted", 0, c);
    }

    @Test
    public void onlyTheNearestOfAQueueIsShown() {
        m.add(Kind.CAR, 0, 9, Lane.OWN);
        m.add(Kind.VAN, 0, 15, Lane.OWN);
        m.add(Kind.MOTORCYCLE, 0.5, 4.5, Lane.OWN);
        draw(2000);
        assertNotNull(of(Kind.CAR));
        assertNull(of(Kind.VAN));
        assertNotNull("persons and two-wheelers have their own place", of(Kind.MOTORCYCLE));
    }

    @Test
    public void anAlertIsShownAtOnceWhereverItIs() {
        draw(500);
        AroundThing t = m.add(Kind.PERSON, 7, 4, Lane.FAR_RIGHT);
        t.confirmed = false;
        m.mark(Place.RIGHT, t, 3, AlertLevel.WARNING);
        draw();
        assertNotNull(of(Kind.PERSON));
        assertEquals(1, of(Kind.PERSON).there, 0);
        assertEquals(AlertLevel.WARNING, of(Kind.PERSON).level);
    }

    @Test
    public void whileReversingAllThatIsNearIsShown() {
        stage = new Stage(520, 392, 18, true, Stage.Scale.BACK);
        m.add(Kind.PERSON, 6, -4, Lane.FAR_RIGHT);
        m.add(Kind.DOG, -5.5, -5, Lane.FAR_LEFT);
        m.add(Kind.CAR, 0, 14, Lane.OWN);
        draw(1500);
        assertNotNull(of(Kind.PERSON));
        assertNotNull(of(Kind.DOG));
        assertNull("far before the car", of(Kind.CAR));
    }

    /** A look that finds it two metres away from where it was expected is no jump, and after a moment it is right. */
    @Test
    public void aCorrectionIsSpread() {
        AroundThing t = m.add(Kind.CAR, 0, 7, Lane.OWN);
        draw(2000);
        float before = y(of(Kind.CAR));
        t.y = 9;
        float most = 0;
        for (int i = 0; i < 90; i++) {
            draw();
            float at = y(of(Kind.CAR));
            most = Math.max(most, Math.abs(at - before));
            before = at;
        }
        assertTrue("in one drawing " + most, most < 0.12f);
        Placed exact = new Placed();
        exact.update(m.state(), stage, now);
        assertEquals(exact.all[0].y, before, 0.1f);
        assertFalse("then nothing has to be drawn", things.moving);
    }

    /** Between two looks it goes on by itself, also while its place is corrected. */
    @Test
    public void itGoesOnWithItsSpeed() {
        AroundThing t = m.add(Kind.CAR, 3.3, 8, Lane.RIGHT);
        t.vy = -4;
        float last = Float.NaN;
        for (int i = 0; i < 60; i++) {
            t.y -= 4 * FRAME / 1000f;
            draw();
            Things.Thing f = of(Kind.CAR);
            if (f == null || i < 30) continue;
            if (!Float.isNaN(last)) assertEquals("the same step each time", 4 * FRAME / 1000f, last - y(f), 0.08f);
            last = y(f);
        }
    }

    @Test
    public void whatIsLostForAMomentDoesNotBlink() {
        AroundThing t = m.add(Kind.CAR, 3.3, 3, Lane.RIGHT);
        draw(2000);
        int id = of(Kind.CAR).id;
        for (int i = 0; i < 5; i++) {
            m.all.clear();
            for (int k = 0; k < 16; k++) {
                draw();
                assertNotNull(of(Kind.CAR));
                assertEquals(1, of(Kind.CAR).there, 0);
                assertFalse(of(Kind.CAR).carried);
            }
            // It comes back with another number and a little elsewhere.
            t = m.add(Kind.CAR, 3.2, 3.5 + 0.2 * i, Lane.RIGHT);
            draw(300);
            assertEquals("one and the same figure", id, of(Kind.CAR).id);
            assertEquals(1, things.count);
        }
        m.all.clear();
        draw(2500);
        assertEquals("gone for good", 0, things.count);
    }

    /** When its place goes from before the car to beside it, or back, the figure goes around the corner and not over the car. */
    @Test
    public void aFigureGoesAroundTheOwnCar() {
        for (int side = -1; side <= 1; side += 2) {
            m.all.clear();
            things = new Placed(new Seats());
            AroundThing t = m.add(Kind.CAR, side * 0.4, 4.7, Lane.OWN);
            draw(2000);
            float before = y(of(Kind.CAR));
            for (int way = 0; way < 2; way++) {
                t.x = t.aside = way == 0 ? side * 2.1f : side * 0.4f;
                t.y = way == 0 ? 0 : 4.7f;
                t.lane = way == 0 ? side < 0 ? Lane.LEFT : Lane.RIGHT : Lane.OWN;
                for (int i = 0; i < 80; i++) {
                    draw();
                    Things.Thing f = of(Kind.CAR);
                    assertFalse("over the car at " + f.x + " " + f.y, Math.abs(f.x) < Stage.CAR_WIDE + f.halfW - 0.05f
                            && Math.abs(f.y) < Stage.CAR_LONG + f.halfL - 0.05f);
                }
                assertEquals("and it gets there", way == 0 ? 0 : before, y(of(Kind.CAR)), 0.1f);
            }
        }
    }

    /** A vehicle that is known to be a bus at last does not get long from one drawing to the next. */
    @Test
    public void aFigureGrowsSlowly() {
        AroundThing t = m.add(Kind.VEHICLE, -3.4, 6, Lane.LEFT);
        draw(2000);
        float along = of(Kind.VEHICLE).along;
        t.along = 11;
        t.wide = 2.5f;
        for (int i = 0; i < 4000 / FRAME; i++) {
            draw();
            float now = of(Kind.VEHICLE).along;
            assertTrue(along + " " + now, now >= along && now - along < 0.5f);
            along = now;
        }
        assertEquals(11, along, 0);
        assertEquals(2.5f, of(Kind.VEHICLE).wide, 0);
    }

    @Test
    public void anotherNameMustLast() {
        AroundThing t = m.add(Kind.CAR, 3.3, 3, Lane.RIGHT);
        draw(1500);
        for (int i = 0; i < 10; i++) {
            t.kind(i % 2 == 0 ? Kind.VAN : Kind.CAR);
            draw(400);
            assertNotNull(of(Kind.CAR));
        }
        t.kind(Kind.VAN);
        draw(1700);
        assertNotNull(of(Kind.VAN));
    }

    /** The colour of an alert never outlasts it. */
    @Test
    public void theAlertEndsWithItsMark() {
        AroundThing t = m.add(Kind.PERSON, 0, 5, Lane.OWN);
        m.mark(Place.FRONT, t, 3, AlertLevel.DANGER);
        draw(500);
        assertEquals(AlertLevel.DANGER, of(Kind.PERSON).level);
        m.all.clear();
        for (com.hadesvault.radar.core.Scene s : m.scenes) s.clear();
        java.util.Arrays.fill(m.levels, AlertLevel.NONE);
        draw();
        assertEquals(AlertLevel.NONE, of(Kind.PERSON).level);
    }

    @Test
    public void afterABreakNothingIsCarriedOn() {
        m.add(Kind.CAR, 0, 7, Lane.OWN);
        draw(1500);
        m.all.clear();
        now += 5000;
        draw();
        assertEquals(0, things.count);
        m.add(Kind.VAN, 0, 7, Lane.OWN);
        now += 5000;
        draw();
        assertEquals("what is there then is there at once", 1, of(Kind.VAN).there, 0);
    }
}
