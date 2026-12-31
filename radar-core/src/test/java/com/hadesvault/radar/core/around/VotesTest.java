/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.source.Place;
import org.junit.Test;

public class VotesTest {
    private static Spot spot(double x, double y, double box) {
        Spot s = new Spot();
        s.kind = Kind.CAR;
        s.score = 0.8f;
        s.x = x;
        s.y = y;
        s.xx = s.yy = 0.2;
        s.middleX = box;
        s.middleY = 0.5;
        s.boxWide = s.boxHigh = 0.2;
        s.fits = true;
        return s;
    }

    /** A camera that looks more often has no more votes than the other one. */
    @Test
    public void eachCameraHasOneVote() {
        Votes v = new Votes(2);
        assertFalse(v.count());
        for (int i = 0; i < 9; i++) v.add(spot(1, 8, 0.5), 0);
        v.add(spot(2, 8, 0.3), 1);
        assertTrue(v.count());
        assertEquals(1.5, v.x, 1e-6);
        assertEquals("not surer than one of them", 0.2, v.xx, 1e-6);
    }

    @Test
    public void anotherBoxIsAnotherPlace() {
        Votes v = new Votes(2);
        for (int i = 0; i < 9; i++) v.add(spot(1, 8, 0.5), 0);
        v.add(spot(3, 8, 0.7), 0);
        v.count();
        assertEquals(3, v.x, 1e-6);
    }

    @Test
    public void nearerTwiceInARowIsMovement() {
        Votes v = new Votes(1);
        double[] y = {12, 12.5, 11.7, 10.5, 12, 10.6, 9.5};
        for (int i = 0; i < y.length; i++) {
            Spot s = spot(0, y[i], 0.5);
            assertEquals("look " + i, i == y.length - 1, v.comes(s, 0));
            v.add(s, 0);
        }
    }

    /** Somebody without protection must not stay drawn too far away until a second look. */
    @Test
    public void whoHasNoProtectionComesWithTheFirstNearerLook() {
        for (Kind k : new Kind[]{Kind.PERSON, Kind.MOTORCYCLE, Kind.CAR}) {
            Votes v = new Votes(1);
            double[] y = {12, 12.5, 11.7, 10.5};
            for (int i = 0; i < y.length; i++) {
                Spot s = spot(0, y[i], 0.5);
                s.kind = k;
                assertEquals(k + " look " + i, i == y.length - 1 && k.vulnerable, v.comes(s, 0));
                v.add(s, 0);
            }
        }
    }

    /** The place of a car and that of a bus in the same box are metres apart. */
    @Test
    public void anotherKindBeginsAnew() {
        Around around = Street.around();
        Street street = new Street();
        around.speed(0, 0);
        street.empty().with(Place.FRONT, Kind.CAR, 0, 9, 0.5f);
        around.look(Place.FRONT, street.look(), 0.4f, 0);
        double y = around.bodies[0].y;
        float[] b = Street.box(Place.FRONT, Kind.CAR, 0, 9);
        for (int i = 1; i < 4; i++) {
            street.empty().with(Kind.BUS, 0.9f, b).look();
            // The same box, but another word for it.
            street.post.kinds[0] = Kind.BUS;
            around.look(Place.FRONT, street.post, 0.4f, i * 300);
        }
        assertEquals(1, around.count);
        Body o = around.bodies[0];
        assertTrue(o.held);
        assertTrue(o.kind + " from " + y + " to " + o.y, o.kind == Kind.BUS && o.y > y + 1);
    }
}
