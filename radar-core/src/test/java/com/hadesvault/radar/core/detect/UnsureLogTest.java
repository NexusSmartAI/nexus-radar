/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.SimpleTimeZone;

public class UnsureLogTest {
    private static final long T = 1_798_420_731_038L;
    private static final LabelMap LABELS = LabelMap.parse("person\ncar\ntruck\nbus\npotted \"plant\\\n");
    private final List<String> lines = new ArrayList<>();
    private final UnsureLog log = new UnsureLog(lines::add, new SimpleTimeZone(330 * 60_000, "test"));
    private long now = 1000;

    private static Track thing(int id, Kind word, float left) {
        Track t = new Track();
        Detection d = new Detection();
        d.set(0, 0.5f, left, 0.3f, left + 0.2f, 0.7f);
        t.begin(id, word, d, 0);
        t.kind = word;
        t.shown = true;
        return t;
    }

    private void look(Track... things) {
        now += 200;
        Tracker all = new Tracker();
        for (Track t : things) all.tracks[all.count++] = t;
        log.look("rec:front", all, LABELS, T, true, 22, now);
    }

    private static void best(Track t, int... classes) {
        for (int i = 0; i < t.best.length; i++) {
            t.best[i] = i < classes.length ? classes[i] : -1;
            t.bestValues[i] = 0.31f - 0.1f * i;
        }
    }

    @Test
    public void aPlainWordIsNotedOnceWithItsBestClasses() {
        Track t = thing(1, Kind.VEHICLE, 0.4f);
        best(t, 1, 2, 3);
        for (int i = 0; i < 20; i++) look(t, thing(2, Kind.CAR, 0.1f));
        assertEquals(Collections.singletonList("{\"t\":1798420731038,\"zone\":330,\"exact\":true,\"view\":\"rec:front\","
                + "\"why\":\"plain\",\"word\":\"vehicle\",\"best\":[[\"car\",0.310],[\"truck\",0.210],[\"bus\",0.110]],"
                + "\"box\":[0.400,0.300,0.600,0.700],\"speed\":\"15-40\"}"), lines);
    }

    @Test
    public void aSingleLookOrSomethingTinyOrNotShownSaysNothing() {
        look(thing(1, Kind.ANIMAL, 0.4f));
        look();
        Track far = thing(2, Kind.VEHICLE, 0.4f);
        far.bottom = 0.33f;
        Track hidden = thing(3, Kind.VEHICLE, 0.1f);
        hidden.shown = false;
        for (int i = 0; i < 9; i++) look(far, hidden);
        look();
        assertEquals(0, lines.size());
    }

    @Test
    public void theNormalWayFromThePlainToTheExactNameIsNoDoubt() {
        look(thing(1, Kind.VEHICLE, 0.4f));
        for (int i = 0; i < 9; i++) look(thing(1, Kind.CAR, 0.4f));
        assertEquals(0, lines.size());
        look(thing(1, Kind.VEHICLE, 0.4f));
        assertTrue(lines.get(0), lines.get(0).contains("\"why\":\"renamed\",\"word\":\"vehicle\",\"was\":\"car\""));
    }

    @Test
    public void anotherNameIsNotedAndFlickeringOnlyOnce() {
        for (int i = 0; i < 30; i++) look(thing(1, i % 2 == 0 ? Kind.CAR : Kind.THREE_WHEELER, 0.4f));
        assertEquals(1, lines.size());
        assertTrue(lines.get(0), lines.get(0).contains("\"why\":\"renamed\",\"word\":\"car\",\"was\":\"three_wheeler\",\"best\":[]"));
    }

    @Test
    public void whatVanishesInTheMiddleIsNotedButNotAtTheEdge() {
        Track far = thing(3, Kind.CAR, 0.6f);
        far.bottom = 0.5f;
        for (int i = 0; i < 3; i++) look(thing(1, Kind.PERSON, 0.4f), thing(2, Kind.CAR, 0.01f), far);
        look();
        assertEquals(1, lines.size());
        assertTrue(lines.get(0), lines.get(0).contains("\"why\":\"gone\",\"word\":\"person\""));
    }

    @Test
    public void afterAPauseNothingHasVanished() {
        for (int i = 0; i < 5; i++) look(thing(1, Kind.PERSON, 0.4f));
        now += 10_000;
        look();
        assertEquals(0, lines.size());
    }

    @Test
    public void aParkedThingWithNewNumbersIsNotNotedAgain() {
        for (int id = 1; id < 40; id++) for (int i = 0; i < 4; i++) look(thing(id, Kind.OBJECT, 0.4f));
        long plain = lines.stream().filter(l -> l.contains("plain")).count();
        assertEquals(1, plain);
    }

    @Test
    public void neverMoreThanAFewLinesInAMinute() {
        Kind[] words = {Kind.VEHICLE, Kind.ANIMAL, Kind.OBJECT};
        for (int i = 0; i < 300 * 60; i++) { // One hour with something new all the time.
            Track t = thing(i / 4 + 1, words[i / 4 % 3], i / 4 % 7 * 0.1f + 0.05f);
            t.top = i / 28 % 5 * 0.1f;
            t.bottom = t.top + 0.3f;
            look(t);
        }
        assertTrue("" + lines.size(), lines.size() > 60 && lines.size() <= UnsureLog.MINUTE_MOST * 61);
        for (String l : lines) assertTrue(l.length() < 280);
    }

    @Test
    public void manyPlainVehiclesLeaveRoomForALostPerson() {
        for (int id = 1; id <= 20; id++) {
            for (int i = 0; i < 4; i++) look(thing(id, id % 2 == 0 ? Kind.VEHICLE : Kind.OBJECT, 0.05f + id % 7 * 0.1f));
        }
        assertEquals(UnsureLog.COMMON_MOST, lines.size());
        for (int i = 0; i < 4; i++) look(thing(50, Kind.PERSON, 0.4f));
        look();
        assertEquals(UnsureLog.COMMON_MOST + 1, lines.size());
        assertTrue(lines.get(UnsureLog.COMMON_MOST).contains("\"why\":\"gone\",\"word\":\"person\""));
    }

    @Test
    public void onlyFixedWordsAndBandsAreWritten() {
        Track t = thing(1, Kind.VEHICLE_OR_CYCLE, 0.4f);
        best(t, 4);
        assertEquals("unknown", UnsureLog.band(Float.NaN));
        assertEquals("[0-5, 5-15, 15-40, over_40]", Arrays.asList(UnsureLog.band(4.9f), UnsureLog.band(5),
                UnsureLog.band(39), UnsureLog.band(40)).toString());
        for (int i = 0; i < 3; i++) look(t);
        assertTrue(lines.get(0), lines.get(0).contains("\"word\":\"vehicle\",\"best\":[[\"potted plant\",0.310]]"));
    }
}
