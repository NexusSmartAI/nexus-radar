/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import java.nio.FloatBuffer;

public class NamingTest {
    private static final LabelMap LABELS =
            LabelMap.parse("person\nbicycle\ncar\nmotorcycle\nbus\ntrain\ntruck\nbird\ndog\nhorse\nchair\ntraffic light\nstop sign");
    private final Naming naming = new Naming(LABELS);

    /** Pairs of a class and its value. */
    private Kind name(float object, Object... values) {
        float[] v = new float[LABELS.size() + 2];
        for (int i = 0; i < values.length; i += 2) {
            for (int k = 0; k < LABELS.size(); k++) {
                if (LABELS.kind(k) == values[i]) {
                    v[k + 2] = (Float) values[i + 1];
                    break;
                }
            }
        }
        naming.read(FloatBuffer.wrap(v), 2, object);
        return naming.kind;
    }

    @Test
    public void aClearNameStays() {
        assertSame(Kind.CAR, name(0.9f, Kind.CAR, 0.8f, Kind.TRUCK, 0.1f));
        assertEquals("both say that it is a vehicle", 0.9f, naming.sure, 1e-4);
        assertEquals(2, naming.label);
        assertSame(Kind.PERSON, name(0.9f, Kind.PERSON, 0.6f, Kind.BICYCLE, 0.02f));
        assertSame(Kind.MOTORCYCLE, name(0.9f, Kind.MOTORCYCLE, 0.6f));
    }

    @Test
    public void unsureInsideOfAGroupIsThePlainWord() {
        assertSame(Kind.VEHICLE, name(0.9f, Kind.CAR, 0.3f, Kind.TRUCK, 0.25f, Kind.BUS, 0.2f));
        assertEquals(0.75f, naming.sure, 1e-4);
        assertSame(Kind.ANIMAL, name(0.9f, Kind.DOG, 0.24f, Kind.HORSE, 0.25f));
        assertSame("a bird has no name of its own", Kind.ANIMAL, name(0.9f, Kind.ANIMAL, 0.7f));
        assertSame(Kind.ROAD_SIGN, name(0.9f, Kind.TRAFFIC_LIGHT, 0.3f, Kind.STOP_SIGN, 0.3f));
        assertSame(Kind.VEHICLE_OR_CYCLE, name(0.9f, Kind.BICYCLE, 0.3f, Kind.MOTORCYCLE, 0.3f));
    }

    @Test
    public void betweenTheGroups() {
        assertSame("cycle or car", Kind.VEHICLE_OR_CYCLE, name(0.9f, Kind.CAR, 0.35f, Kind.MOTORCYCLE, 0.3f));
        assertEquals(0.65f, naming.sure, 1e-4);
        assertSame("a rider", Kind.MOTORCYCLE, name(0.9f, Kind.PERSON, 0.3f, Kind.MOTORCYCLE, 0.4f));
        assertEquals(0.7f, naming.sure, 1e-4);
        assertSame(Kind.PERSON, name(0.9f, Kind.PERSON, 0.4f, Kind.MOTORCYCLE, 0.3f));
        assertSame("person and dog are not added up", Kind.PERSON, name(0.9f, Kind.PERSON, 0.4f, Kind.DOG, 0.3f));
        assertEquals(0.4f, naming.sure, 1e-4);
    }

    @Test
    public void trainsStandAlone() {
        assertSame(Kind.TRAIN, name(0.9f, Kind.TRAIN, 0.8f, Kind.BUS, 0.1f));
        assertSame(Kind.BUS, name(0.9f, Kind.TRAIN, 0.3f, Kind.BUS, 0.4f));
        assertEquals(0.4f, naming.sure, 1e-4);
    }

    @Test
    public void aThingWithoutAName() {
        assertSame(Kind.OBJECT, name(0.8f, Kind.CAR, 0.1f));
        assertEquals(1, naming.sure, 0);
        assertEquals(-1, naming.label);
        assertNull("nor is it sure that there is anything", name(0.3f, Kind.CAR, 0.1f));
        assertNull("damaged", name(0.9f, Kind.CAR, Float.NaN));
        assertEquals("more than all is not possible", 1, sure(0.9f, 0.8f), 0);
    }

    private float sure(float car, float truck) {
        name(0.9f, Kind.CAR, car, Kind.TRUCK, truck);
        return naming.sure;
    }

    @Test
    public void namesInTheLabelFile() {
        assertSame(Kind.THREE_WHEELER, Kind.byName("three_wheeler"));
        assertSame(Kind.THREE_WHEELER, Kind.byName(" Three-Wheeler"));
        assertSame(Kind.TRUCK, Kind.byName("lorry"));
        assertSame(Kind.SPEED_HUMP, Kind.byName("speed_hump"));
        assertSame(Kind.VEHICLE, Kind.byName("vehicle"));
        assertSame(Kind.ANIMAL, Kind.byName("zebra"));
        assertNull(Kind.byName("chair"));
        assertNull(Kind.byName(""));
    }

    @Test
    public void animalsThatStandOnNoRoad() {
        LabelMap all = LabelMap.parse("person\nElephant\ncow\nzebra\ndog\nbear\ngiraffe\nteddy bear");
        boolean[] odd = {false, true, false, true, false, true, true, false};
        for (int i = 0; i < odd.length; i++) assertEquals(all.name(i), odd[i], all.odd(i));
        assertEquals("a thing without a name", false, all.odd(-1));
    }

    @Test
    public void whatAModelKnows() {
        assertEquals(false, LABELS.knowsTheRoads);
        assertEquals(false, LABELS.knowsLowThings);
        LabelMap trained = LabelMap.parse("person\ncar\nvan\nthree_wheeler\ncone");
        assertEquals(true, trained.knowsTheRoads);
        assertEquals(true, trained.knowsLowThings);
    }
}
