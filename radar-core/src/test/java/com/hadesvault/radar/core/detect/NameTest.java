/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import static org.junit.Assert.assertSame;

import org.junit.Test;

public class NameTest {
    private final Name name = new Name();

    private Kind looks(Kind... kinds) {
        Kind k = name.begin(kinds[0]);
        for (int i = 1; i < kinds.length; i++) k = name.look(kinds[i]);
        return k;
    }

    @Test
    public void anExactVehicleNeedsTwoLooks() {
        assertSame(Kind.VEHICLE, looks(Kind.CAR));
        assertSame(Kind.CAR, looks(Kind.CAR, Kind.CAR));
        assertSame("people and animals have their name at once", Kind.DOG, looks(Kind.DOG));
        assertSame(Kind.VEHICLE, looks(Kind.CAR, Kind.TRUCK));
        assertSame(Kind.VEHICLE, looks(Kind.CAR, Kind.TRUCK, Kind.CAR, Kind.TRUCK, Kind.CAR));
        assertSame(Kind.CAR, looks(Kind.VEHICLE, Kind.CAR, Kind.VEHICLE, Kind.CAR, Kind.CAR));
    }

    @Test
    public void goesBackOnlyWithGoodReason() {
        Kind c = Kind.CAR;
        Kind t = Kind.TRUCK;
        assertSame(c, looks(c, c, c, c, t));
        assertSame(c, looks(c, c, c, c, Kind.VEHICLE, Kind.VEHICLE, Kind.VEHICLE, Kind.VEHICLE));
        assertSame(Kind.VEHICLE, looks(c, c, t, t));
        assertSame(t, looks(c, c, t, t, t));
        assertSame(c, looks(c, c, Kind.VEHICLE, Kind.VEHICLE));
        assertSame("nobody could say it for long", Kind.VEHICLE, looks(c, c, Kind.VEHICLE, Kind.VEHICLE, Kind.VEHICLE,
                Kind.VEHICLE, Kind.VEHICLE));
    }

    @Test
    public void aThingGetsAName() {
        assertSame(Kind.PERSON, looks(Kind.OBJECT, Kind.OBJECT, Kind.PERSON));
        assertSame(Kind.VEHICLE, looks(Kind.OBJECT, Kind.BUS));
        assertSame("and keeps it", Kind.CAR, looks(Kind.CAR, Kind.CAR, Kind.OBJECT, Kind.OBJECT, Kind.OBJECT));
    }

    @Test
    public void anotherGroup() {
        assertSame("a rider", Kind.MOTORCYCLE, looks(Kind.PERSON, Kind.MOTORCYCLE));
        assertSame(Kind.MOTORCYCLE, looks(Kind.MOTORCYCLE, Kind.PERSON, Kind.PERSON, Kind.PERSON));
        assertSame(Kind.MOTORCYCLE, looks(Kind.MOTORCYCLE, Kind.VEHICLE));
        assertSame("the careful side", Kind.VEHICLE_OR_CYCLE, looks(Kind.MOTORCYCLE, Kind.VEHICLE, Kind.VEHICLE));
        assertSame(Kind.PERSON, looks(Kind.PERSON, Kind.DOG));
        assertSame(Kind.DOG, looks(Kind.PERSON, Kind.DOG, Kind.DOG));
    }

    @Test
    public void aVehicleCanTurnOutToBeATwoWheeler() {
        Kind v = Kind.VEHICLE;
        Kind m = Kind.MOTORCYCLE;
        assertSame(m, looks(v, v, v, m, m));
        assertSame("one look is enough for the careful limits", Kind.VEHICLE_OR_CYCLE, looks(v, v, v, m));
        assertSame(Kind.VEHICLE_OR_CYCLE, looks(Kind.BUS, Kind.BUS, Kind.BUS, Kind.BUS, m));
        assertSame(m, looks(Kind.CAR, Kind.CAR, m, m, m));
    }

    @Test
    public void theCarefulLimitsStayForSomeLooks() {
        Kind v = Kind.VEHICLE;
        Kind either = Kind.VEHICLE_OR_CYCLE;
        assertSame(either, looks(either, v));
        assertSame(either, looks(either, v, v));
        assertSame(v, looks(either, v, v, v));
        assertSame(either, looks(either, either, v, v, v, v));
    }

    /** Named after a two-wheeler that was only seen weakly: a real rider keeps it, somebody who walked past one gets his name back. */
    @Test
    public void aWeakTwoWheelerIsBelievedForSomeLooks() {
        Kind p = Kind.PERSON;
        assertSame(p, name.begin(p));
        assertSame(Kind.MOTORCYCLE, name.look(Kind.MOTORCYCLE, false, false, true));
        assertSame(Kind.MOTORCYCLE, name.look(p));
        assertSame(Kind.MOTORCYCLE, name.look(p));
        assertSame(Kind.MOTORCYCLE, name.look(Kind.MOTORCYCLE, false, false, true));
        name.look(p);
        name.look(p);
        assertSame("three looks in a row", p, name.look(p));
        name.look(Kind.MOTORCYCLE, false, false, true);
        name.look(Kind.MOTORCYCLE);
        for (int i = 0; i < 9; i++) assertSame("once surely seen", Kind.MOTORCYCLE, name.look(p));
    }

    @Test
    public void aSizeThatDoesNotFitTakesTheNameAway() {
        looks(Kind.BUS, Kind.BUS);
        assertSame("only not proved", Kind.BUS, name.look(Kind.VEHICLE, false, false, false));
        assertSame(Kind.VEHICLE, name.look(Kind.VEHICLE, false, true, false));
        looks(Kind.CAR, Kind.CAR, Kind.CAR, Kind.CAR);
        assertSame("no car can be too small for a bus", Kind.CAR, name.look(Kind.VEHICLE, false, true, false));
        name.look(Kind.VEHICLE, true, false, false);
        assertSame(Kind.VEHICLE, name.look(Kind.VEHICLE, true, false, false));
    }
}
