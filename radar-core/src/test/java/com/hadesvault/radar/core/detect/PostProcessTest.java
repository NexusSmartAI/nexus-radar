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

import com.hadesvault.radar.core.Zone;

import org.junit.Test;

public class PostProcessTest {
    public static final LabelMap LABELS = LabelMap.parse("person\nbicycle\ncar\n???\ntruck\ntoaster\ndog\ntrain");
    public static final int PERSON = 0, CAR = 2, TRUCK = 4, TOASTER = 5, TRAIN = 7;

    public static Detection d(int label, float score, float l, float t, float r, float b) {
        Detection d = new Detection();
        d.set(label, score, l, t, r, b);
        return d;
    }

    private static PostProcess run(Detection... raw) {
        PostProcess p = new PostProcess();
        p.run(raw, raw.length, LABELS, 0.5f);
        return p;
    }

    @Test
    public void keepsOnlyWantedAndSure() {
        PostProcess p = run(d(PERSON, 0.6f, 0, 0, 0.2f, 0.5f), d(TOASTER, 0.9f, 0, 0, 1, 1),
                d(CAR, 0.4f, 0, 0, 1, 1), d(3, 0.9f, 0, 0, 1, 1), d(-1, 0.9f, 0, 0, 1, 1), d(999, 0.9f, 0, 0, 1, 1));
        assertEquals(1, p.count);
        assertSame(Kind.PERSON, p.kinds[0]);
    }

    @Test
    public void refusesDamagedValues() {
        float nan = Float.NaN;
        assertEquals(0, run(d(PERSON, nan, 0, 0, 1, 1), d(PERSON, 0.9f, nan, 0, 1, 1), d(PERSON, 7, 0, 0, 1, 1),
                d(PERSON, 0.9f, 0.8f, 0, 0.2f, 1), d(PERSON, 0.9f, 1.2f, 0, 1.5f, 1)).count);
        PostProcess p = run(d(PERSON, 0.9f, -0.5f, 0.5f, 0.5f, 9));
        assertEquals(0, p.found[0].left, 0);
        assertEquals(1, p.found[0].bottom, 0);
    }

    @Test
    public void removesDoublesInsideAGroupOnly() {
        PostProcess p = run(d(CAR, 0.6f, 0.1f, 0.1f, 0.5f, 0.5f), d(TRUCK, 0.8f, 0.12f, 0.1f, 0.5f, 0.5f),
                d(PERSON, 0.7f, 0.1f, 0.1f, 0.5f, 0.5f), d(CAR, 0.55f, 0.6f, 0.1f, 0.9f, 0.5f));
        assertEquals(3, p.count);
        assertSame("a lorry needs a measured size", Kind.VEHICLE, p.kinds[0]);
        assertSame(Kind.PERSON, p.kinds[1]);
        assertSame("too high for a car", Kind.VEHICLE, p.kinds[2]);
    }

    @Test
    public void keepsTheBestWhenThereAreTooMany() {
        Detection[] raw = new Detection[60];
        for (int i = 0; i < 60; i++) {
            float x = (i % 10) * 0.1f;
            float y = (i / 10) * 0.15f;
            raw[i] = d(PERSON, 0.5f + i * 0.005f, x, y, x + 0.08f, y + 0.1f);
        }
        PostProcess p = run(raw);
        assertEquals(PostProcess.MAX, p.count);
        assertSame(raw[59], p.found[0]);
        assertSame(raw[28], p.found[31]);
        p.run(raw, 5000, LABELS, 0.5f);
        assertEquals(PostProcess.MAX, p.count);
        p.run(raw, -3, LABELS, 0.5f);
        assertEquals(0, p.count);
    }

    @Test
    public void labelFiles() {
        assertSame(Kind.DOG, LABELS.kind(6));
        assertSame(Kind.MOTORCYCLE, LabelMap.parse("Person\r\nmotorbike\r\n").kind(1));
        assertNull(LabelMap.parse("cat\ndog"));
        assertNull(LabelMap.parse("person\n" + "x\n".repeat(LabelMap.MAX_LABELS)));
    }

    /** A model gives many boxes for one big object. They must not push out the small one beside it. */
    @Test
    public void manyBoxesOfOneObjectLeaveRoomForOthers() {
        Detection[] raw = new Detection[200];
        for (int i = 0; i < 199; i++) raw[i] = d(CAR, 0.9f, 0, 0.001f * (i % 5), 0.5f, 0.9f);
        raw[199] = d(PERSON, 0.6f, 0.8f, 0.1f, 0.9f, 0.5f);
        PostProcess p = run(raw);
        assertEquals(2, p.count);
        assertSame(Kind.PERSON, p.kinds[1]);
    }

    @Test
    public void lastLineBreakIsNotAClass() {
        assertEquals(2, LabelMap.parse("person\ncar\n").size());
        assertEquals(2, LabelMap.parse("person\ncar").size());
    }

    static Detection named(Kind kind, float score, float l, float t, float r, float b) {
        Detection d = d(-1, score, l, t, r, b);
        d.kind = kind;
        return d;
    }

    @Test
    public void aRiderIsOneThing() {
        PostProcess p = run(named(Kind.MOTORCYCLE, 0.6f, 0.4f, 0.4f, 0.6f, 0.9f), named(Kind.PERSON, 0.8f, 0.43f, 0.3f, 0.57f, 0.8f),
                named(Kind.PERSON, 0.7f, 0.58f, 0.3f, 0.7f, 0.9f));
        assertEquals("the one beside it stays", 2, p.count);
        assertSame(Kind.PERSON, p.kinds[0]);
        assertEquals(0.58f, p.found[0].left, 0);
        assertSame(Kind.MOTORCYCLE, p.kinds[1]);
        assertEquals("as sure as its rider", 0.8f, p.found[1].score, 0);
        p = run(named(Kind.CAR, 0.9f, 0.1f, 0.3f, 0.9f, 0.8f), named(Kind.PERSON, 0.6f, 0.4f, 0.4f, 0.5f, 0.8f));
        assertEquals("a person before a car is never left out", 2, p.count);
        p = run(named(Kind.BICYCLE, 0.9f, 0.4f, 0.4f, 0.6f, 0.6f), named(Kind.PERSON, 0.6f, 0.42f, 0.4f, 0.58f, 0.8f));
        assertEquals("nor one before a bicycle", 2, p.count);
    }

    @Test
    public void aPersonOnAWeaklySeenTwoWheelerIsARider() {
        Detection rider = named(Kind.PERSON, 0.8f, 0.43f, 0.3f, 0.57f, 0.8f);
        rider.cycle = Kind.MOTORCYCLE;
        PostProcess p = run(rider, named(Kind.PERSON, 0.7f, 0.7f, 0.3f, 0.8f, 0.8f));
        assertEquals(2, p.count);
        assertSame(Kind.MOTORCYCLE, p.kinds[0]);
        assertTrue(p.found[0].rider);
        assertEquals("as sure as before", 0.8f, p.found[0].score, 0);
        assertSame(Kind.PERSON, p.kinds[1]);
        p = run(named(Kind.MOTORCYCLE, 0.9f, 0.4f, 0.45f, 0.6f, 0.7f), rider);
        assertEquals("beside a surely seen one his mark stays too", 2, p.count);
    }

    @Test
    public void theOwnLampIsNoRider() {
        Detection lamp = named(Kind.PERSON, 0.6f, 0, 0.31f, 0.13f, 0.99f);
        WideView rear = WideView.of(com.hadesvault.radar.core.source.Place.REAR);
        assertFalse(rear.ownCar(lamp, Kind.MOTORCYCLE));
        lamp.rider = true;
        assertTrue("whatever is seen below it", rear.ownCar(lamp, Kind.MOTORCYCLE));
    }

    /** So a wrong name never makes a warning weaker. */
    @Test
    public void aTwoWheelerIsAsCarefullyTreatedAsAPerson() {
        for (Kind k : new Kind[]{Kind.BICYCLE, Kind.MOTORCYCLE, Kind.VEHICLE_OR_CYCLE}) {
            assertEquals(Kind.PERSON.vulnerable, k.vulnerable);
            assertEquals(Kind.PERSON.moves(), k.moves());
            assertEquals(Kind.PERSON.sizeFactor, k.sizeFactor, 0);
            assertEquals(Kind.PERSON.doubt, k.doubt, 0);
        }
    }

    @Test
    public void whereAWeakTwoWheelerMustBe() {
        Detection person = d(PERSON, 0.8f, 0.4f, 0.2f, 0.5f, 0.8f);
        assertTrue(PostProcess.sits(person, d(1, 0.1f, 0.38f, 0.5f, 0.52f, 0.85f)));
        assertFalse("beside him", PostProcess.sits(person, d(1, 0.1f, 0.5f, 0.5f, 0.64f, 0.85f)));
        assertFalse("behind him, further up", PostProcess.sits(person, d(1, 0.1f, 0.38f, 0.2f, 0.52f, 0.5f)));
        assertFalse("flat", PostProcess.sits(person, d(1, 0.1f, 0.38f, 0.7f, 0.52f, 0.8f)));
        assertFalse("a whole row of them", PostProcess.sits(person, d(1, 0.1f, 0.2f, 0.5f, 0.7f, 0.85f)));
    }

    @Test
    public void twoAnswersForOneThing() {
        PostProcess p = run(named(Kind.MOTORCYCLE, 0.7f, 0.4f, 0.4f, 0.6f, 0.9f), named(Kind.CAR, 0.6f, 0.4f, 0.4f, 0.6f, 0.88f));
        assertEquals(1, p.count);
        assertSame(Kind.VEHICLE_OR_CYCLE, p.kinds[0]);
        assertTrue("the careful side", p.kinds[0].vulnerable);
        p = run(named(Kind.MOTORCYCLE, 0.95f, 0.4f, 0.4f, 0.6f, 0.9f), named(Kind.CAR, 0.5f, 0.4f, 0.4f, 0.6f, 0.88f));
        assertEquals(1, p.count);
        assertSame(Kind.MOTORCYCLE, p.kinds[0]);
    }

    @Test
    public void somethingWithoutANameStandsAlone() {
        PostProcess p = run(named(Kind.OBJECT, 0.9f, 0.4f, 0.4f, 0.6f, 0.9f), named(Kind.PERSON, 0.6f, 0.4f, 0.4f, 0.6f, 0.8f),
                named(Kind.OBJECT, 0.8f, 0.1f, 0.4f, 0.2f, 0.9f));
        assertEquals("not where a person is", 2, p.count);
        assertSame(Kind.PERSON, p.kinds[0]);
        assertSame(Kind.OBJECT, p.kinds[1]);
    }

    @Test
    public void onlyThingsInTheWayStay() {
        PostProcess p = run(named(Kind.OBJECT, 0.9f, 0.45f, 0.5f, 0.55f, 0.8f), named(Kind.OBJECT, 0.8f, 0, 0.5f, 0.05f, 0.8f),
                named(Kind.OBJECT, 0.7f, 0.7f, 0.2f, 0.75f, 0.5f), named(Kind.PERSON, 0.7f, 0, 0.2f, 0.05f, 0.5f));
        assertEquals(4, p.count);
        InTheWay.keep(p, null, new Zone(0.5f, 0.8f, 0.3f));
        assertEquals(2, p.count);
        assertSame(Kind.PERSON, p.kinds[0]);
        assertEquals(0.45f, p.found[1].left, 0);
    }

    @Test
    public void inTheStripTheDistanceCounts() {
        WideView rear = WideView.of(com.hadesvault.radar.core.source.Place.REAR);
        PostProcess p = run(named(Kind.OBJECT, 0.9f, 0.45f, 0.4f, 0.55f, 0.8f), named(Kind.OBJECT, 0.8f, 0.45f, 0.1f, 0.55f, 0.38f),
                named(Kind.OBJECT, 0.7f, 0.1f, 0.2f, 0.9f, 0.9f));
        assertEquals(3, p.count);
        InTheWay.keep(p, rear, null);
        assertEquals("one is far away and one is a wall", 1, p.count);
        assertEquals(0.8f, p.found[0].bottom, 0);
    }
}
