/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

public class GroundTest {
    private static Spot place(Place p, Kind k, float... b) {
        Detection d = new Detection();
        d.set(0, 0.9f, b[0], b[1], b[2], b[3]);
        Spot s = new Spot();
        s.kind = k;
        Street.ground(p).place(d, s);
        return s;
    }

    /** The answers of the study for the same boxes, calculated by its own program. */
    @Test
    public void theSameAnswersAsInTheStudy() {
        check(place(Place.FRONT, Kind.MOTORCYCLE, 0.47f, 0.35f, 0.5f, 0.58f), -0.189, 6.88, 0.071, 0.314);
        check(place(Place.REAR, Kind.CAR, 0.58f, 0.24f, 0.7f, 0.55f), 2.024, -8.116, 0.107, 0.218);
        check(place(Place.RIGHT, Kind.CAR, 0.35f, 0.3f, 0.72f, 0.74f), 4.795, 1.265, 0.08, 0.132);
        check(place(Place.LEFT, Kind.PERSON, 0.6f, 0.28f, 0.66f, 0.7f), -3.235, 2.326, 0.086, 0.139);
    }

    private static void check(Spot s, double x, double y, double xx, double yy) {
        assertTrue(s.fits);
        assertEquals(x, s.x, 0.03);
        assertEquals(y, s.y, 0.06);
        assertEquals(xx, s.xx, 0.01);
        assertEquals(yy, s.yy, 0.02);
    }

    @Test
    public void aThingComesBackToItsPlace() {
        int seen = 0;
        for (Place p : Street.PLACES) {
            for (Kind k : new Kind[]{Kind.CAR, Kind.MOTORCYCLE, Kind.PERSON}) {
                for (double x = -7; x <= 7; x += 1.75) {
                    for (double y = -9; y <= 9; y += 3) {
                        if (Math.abs(x) < 2 && Math.abs(y) < 4.5) continue;
                        float[] b = Street.box(p, k, x, y);
                        if (b == null || b[0] < 0.04f || b[2] > 0.96f || b[3] > 0.98f || b[2] - b[0] < 0.01f) continue;
                        Spot s = place(p, k, b);
                        String what = p + " " + k + " " + x + " " + y + " -> " + s.x + " " + s.y;
                        assertTrue(what, s.fits);
                        double error = 0.1 + 0.03 * Math.hypot(x, y);
                        assertEquals(what, x, s.x, error);
                        assertEquals(what, y, s.y, error);
                        seen++;
                    }
                }
            }
        }
        assertTrue("only " + seen, seen > 100);
    }

    @Test
    public void twoCamerasGiveOnePlace() {
        Spot a = place(Place.FRONT, Kind.CAR, Street.box(Place.FRONT, Kind.CAR, 4, 7));
        Spot b = place(Place.RIGHT, Kind.CAR, Street.box(Place.RIGHT, Kind.CAR, 4, 7));
        assertEquals(a.x, b.x, 0.3);
        assertEquals(a.y, b.y, 0.4);
    }

    @Test
    public void fartherIsLessSure() {
        double before = 0;
        for (double y = 5; y <= 25; y += 5) {
            Spot s = place(Place.FRONT, Kind.CAR, Street.box(Place.FRONT, Kind.CAR, 0, y));
            assertTrue(s.yy > before);
            before = s.yy;
        }
        assertTrue("20 m and more is only a rough guess: " + before, before > 4);
    }

    /**
     * Its sides are 4 m apart, not 1.7. A box alone cannot tell that it stands across, and nearly always it does not; but how near
     * it is must be right all the same.
     */
    @Test
    public void aCarAcrossTheRoadIsNotNearer() {
        float[] wide = Street.box(Place.FRONT, Kind.CAR, 0, 8);
        double low = 8 - 2.1 - 1.85;
        double half = Math.toDegrees(Math.atan2(2.1, low)) / 176;
        for (Kind k : new Kind[]{Kind.CAR, Kind.VEHICLE}) {
            Spot s = place(Place.FRONT, k, (float) (0.5 - half), wide[1], (float) (0.5 + half), wide[3]);
            assertEquals(0, s.x, 0.2);
            double end = s.y - (s.fits ? s.along() : s.wide()) / 2;
            assertEquals(k + " " + s.fits + " " + s.form, low + 1.85, end, 0.6);
        }
    }

    /** Real boxes of buses that drove beside the car, right and left. Their front ends were drawn before the own car, at 4 m. */
    @Test
    public void aBusBesideIsNotAhead() {
        for (float end = 0.8f; end <= 1; end += 0.02f) {
            for (float low = 0.83f; low < 0.99f; low += 0.05f) {
                Spot left = place(Place.LEFT, Kind.VEHICLE, 0, 0.01f, end, low);
                Spot right = place(Place.RIGHT, Kind.VEHICLE, 1 - end, 0.01f, 1, low);
                String what = end + " " + low + " -> " + left.x + " " + left.y + ", " + right.x + " " + right.y;
                assertTrue(what, left.x < -2.2 && Math.abs(left.y) < 3);
                assertTrue(what, right.x > 2.2 && Math.abs(right.y) < 3);
            }
        }
    }

    /** Boxes that no usual thing can have still say where something is. */
    @Test
    public void whatDoesNotFitStillHasADirection() {
        Spot s = place(Place.FRONT, Kind.CAR, 0.4f, 0.1f, 0.405f, 0.95f);
        assertFalse(s.fits);
        assertTrue("to the left, before the car: " + s.x + " " + s.y, s.x < 0 && s.y > 1.85);
        assertTrue(s.xx > 0 && s.yy > 1);
        Spot sky = place(Place.FRONT, Kind.PERSON, 0.7f, 0.05f, 0.71f, 0.2f);
        assertTrue("far to the right: " + sky.x + " " + sky.y, sky.x > 5 && sky.y > 5);
    }

    @Test
    public void everyBoxHasAPlaceAndAnError() {
        for (Place p : Street.PLACES) {
            for (Kind k : Kind.values()) {
                for (float l = 0; l < 1; l += 0.12f) {
                    for (float w = 0.01f; l + w <= 1; w *= 3) {
                        for (float b = 0.05f; b <= 1; b += 0.13f) {
                            Spot s = place(p, k, l, Math.max(0, b - 0.3f), l + w, b);
                            assertTrue(Math.abs(s.x) < 45 && Math.abs(s.y) < 45);
                            assertTrue(s.xx > 0 && s.yy > 0 && s.xx * s.yy > s.xy * s.xy);
                        }
                    }
                }
            }
        }
    }

    /** The picture of a thing moves, and the thing with it. */
    @Test
    public void aMovedPictureMovesThePlace() {
        Spot before = place(Place.RIGHT, Kind.CAR, Street.box(Place.RIGHT, Kind.CAR, 4, 3));
        Spot after = place(Place.RIGHT, Kind.CAR, Street.box(Place.RIGHT, Kind.CAR, 4, 1));
        Spot moved = new Spot();
        Street.ground(Place.RIGHT).moved(before, after.footX - before.footX, after.footY - before.footY, moved);
        assertEquals(4, moved.x, 0.6);
        assertEquals(1, moved.y, 0.6);
        Street.ground(Place.RIGHT).moved(before, 0, 0, moved);
        assertEquals(before.x, moved.x, 1e-6);
    }

    @Test
    public void nothingIsKnownAboutOtherPlaces() {
        assertNotNull(Street.CAR.of(Place.REAR));
        assertEquals(null, Street.CAR.of(Place.TOP));
        assertFalse(new Around(new CarCameras(null, null, null, null, 0.9, 2, -1), Traffic.UNKNOWN)
                .view(Place.FRONT, Street.view(Place.FRONT), false));
    }
}
