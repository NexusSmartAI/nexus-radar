/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

public class SizeProofTest {
    private static final WideView FRONT = WideView.of(Place.FRONT);

    /** A box in the front strip, which reaches from 22 degrees above the horizon to 34 below. Turn is 176 degrees wide. */
    private static Detection box(float up, float down, float wide) {
        Detection d = PostProcessTest.d(0, 0.9f, 0.5f - wide / 352, (22 - up) / 56, 0.5f + wide / 352, (22 + down) / 56);
        d.bestValues[0] = 0.95f;
        return d;
    }

    private static Kind check(Kind k, Detection d) {
        return SizeProof.check(k, d, FRONT, 3);
    }

    @Test
    public void measures() {
        // The camera is at 0.68 m, so the road 10 degrees down is 3.86 m away.
        FRONT.measure(box(20, 10, 40));
        assertTrue(FRONT.exact);
        assertEquals(0.68 + 3.86 * Math.tan(Math.toRadians(20)), FRONT.tall, 0.02);
        assertEquals(3.86 * Math.toRadians(40), FRONT.wide, 0.02);
        FRONT.measure(box(5, 3, 10));
        assertFalse("farther away it is at least so big", FRONT.exact);
        assertEquals(0.68 + 6.47 * Math.tan(Math.toRadians(5)), FRONT.tall, 0.02);
        FRONT.measure(box(22, 20, 40));
        assertFalse("cut off above", FRONT.exact);
    }

    @Test
    public void aBusIsBig() {
        Detection threeWheeler = box(14, 10, 20); // 1.6 m high.
        Detection bus = box(21, 7, 60); // 2.8 m high.
        for (Kind k : new Kind[]{Kind.BUS, Kind.TRUCK}) {
            assertSame(Kind.VEHICLE, check(k, threeWheeler));
            assertTrue(threeWheeler.notBig);
            assertSame(k, check(k, bus));
            assertFalse(bus.notBig);
            assertSame("not measured", Kind.VEHICLE, SizeProof.check(k, bus, null, 3));
            Detection far = box(9, 3, 20);
            assertSame("too far away", Kind.VEHICLE, check(k, far));
            assertFalse("which says nothing against it", far.notBig);
        }
        assertSame("a van", Kind.VEHICLE, check(Kind.BUS, box(14, 7, 60)));
        assertSame("straight ahead and cut off above", Kind.BUS, check(Kind.BUS, box(22, 8, 45)));
        bus.bestValues[0] = 0.6f;
        assertSame("not sure", Kind.VEHICLE, check(Kind.BUS, bus));
    }

    @Test
    public void aCarIsLowAndWide() {
        assertSame(Kind.CAR, check(Kind.CAR, box(10, 10, 40)));
        assertSame("higher than wide", Kind.VEHICLE, check(Kind.CAR, box(13, 10, 20)));
        Detection high = box(21, 10, 60);
        assertSame("too high", Kind.VEHICLE, check(Kind.CAR, high));
        assertTrue(high.notCar);
        Detection bus = box(4, 8, 75);
        assertSame("too long", Kind.VEHICLE, check(Kind.CAR, bus));
        assertTrue(bus.notCar);
        assertSame("far away", Kind.CAR, check(Kind.CAR, box(4, 5, 15)));
        assertSame(Kind.VEHICLE, check(Kind.CAR, box(4, 5, 7)));
        assertSame("too small to be sure", Kind.VEHICLE, check(Kind.CAR, box(3, 4, 12)));
        Detection unsure = box(10, 10, 40);
        unsure.bestValues[0] = 0.5f;
        assertSame(Kind.VEHICLE, check(Kind.CAR, unsure));
        assertFalse(unsure.notCar);
    }

    @Test
    public void aWallIsNoPersonAndNoTrain() {
        assertSame(Kind.OBJECT, check(Kind.PERSON, box(20, 30, 150)));
        assertSame("right at the camera", Kind.PERSON, check(Kind.PERSON, box(20, 34, 125)));
        assertSame(Kind.OBJECT, check(Kind.TRAIN, box(10, 15, 120)));
        assertSame(Kind.VEHICLE, check(Kind.TRAIN, box(10, 10, 60)));
        Detection fence = box(10, 15, 120);
        check(Kind.VEHICLE, fence);
        assertEquals("must be surer", SizeProof.WIDE_DOUBT, fence.doubt, 0);
    }

    @Test
    public void aSignHangsHigh() {
        for (Kind k : new Kind[]{Kind.TRAFFIC_LIGHT, Kind.STOP_SIGN, Kind.ROAD_SIGN}) {
            assertSame(k, check(k, box(15, -5, 5)));
            assertNull(check(k, box(5, 10, 5)));
        }
    }

    @Test
    public void aSmallCowIsAnAnimal() {
        assertSame(Kind.ANIMAL, check(Kind.HORSE, box(2, 10, 15)));
        assertSame(Kind.HORSE, check(Kind.HORSE, box(12, 10, 30)));
        assertSame("they were walls", Kind.ANIMAL, check(Kind.ELEPHANT, box(12, 10, 30)));
        assertSame(Kind.DOG, check(Kind.DOG, box(2, 10, 15)));
        assertSame(Kind.PERSON, check(Kind.PERSON, box(2, 10, 15)));
    }
}
