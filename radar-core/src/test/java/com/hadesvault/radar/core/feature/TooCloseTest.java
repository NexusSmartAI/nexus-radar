/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.Track;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import org.junit.Test;

/** The distance behind the vehicle ahead, from its place in metres. The drawn lines are in TrackFeaturesTest. */
public class TooCloseTest {
    private static final long STEP = 500;
    private final Look l = new Look(new TooClose(), Place.FRONT, 36); // 10 m/s, so metres are tenths of a second.
    private int ids;

    public TooCloseTest() {
        l.sight.source = SourceConfig.recorder(Place.FRONT);
    }

    private Track put(Kind k, float middle) {
        Track t = l.put(++ids, k, middle - 0.06f, 0.4f, middle + 0.06f, 0.6f);
        t.grows = true;
        t.inWay = true;
        return t;
    }

    private AlertLevel look(Track t, float gap) {
        t.calm();
        t.gap = gap;
        t.lastMs = l.now + STEP;
        t.matched = true;
        return l.objects(STEP);
    }

    private AlertLevel last(Track t, float gap, int looks) {
        AlertLevel a = AlertLevel.NONE;
        for (int i = 0; i < looks; i++) a = look(t, gap);
        assertEquals("the drawing shows what is told", a, t.level);
        return a;
    }

    private void drive(float kmh) {
        l.sight.motion = new Motion(kmh, Motion.Choice.NONE);
    }

    @Test
    public void carefulBelowOneSecondAndDangerBelowHalf() {
        assertEquals(AlertLevel.NONE, last(put(Kind.CAR, 0.5f), 10.2f, 10));
        l.tracker.clear();
        l.feature.reset(l.sight.source.id);
        Track t = put(Kind.CAR, 0.5f);
        assertEquals("not at once", AlertLevel.NONE, last(t, 9, 3));
        assertEquals(AlertLevel.WARNING, look(t, 9));
        assertNull("the words are its own", l.kind);
        assertEquals("each level for some time", AlertLevel.WARNING, last(t, 4, 3));
        assertEquals(AlertLevel.DANGER, look(t, 4));
    }

    @Test
    public void nothingChangesInTheRoomBetweenTwoLimits() {
        Track t = put(Kind.CAR, 0.5f);
        last(t, 4.5f, 5);
        for (int i = 0; i < 20; i++) assertEquals(AlertLevel.DANGER, look(t, i % 2 == 0 ? 4.8f : 5.5f));
        assertEquals("one look can be wrong", AlertLevel.DANGER, look(t, 6.5f));
        assertEquals(AlertLevel.WARNING, look(t, 6.5f));
        for (int i = 0; i < 20; i++) assertEquals(AlertLevel.WARNING, look(t, i % 2 == 0 ? 9.5f : 11));
        assertEquals(AlertLevel.WARNING, look(t, 11.6f));
        assertEquals(AlertLevel.NONE, look(t, 11.6f));
        assertEquals("one look is not enough to begin again", AlertLevel.NONE, look(t, 9));
    }

    @Test
    public void onlyWherePlacesAreGood() {
        drive(72);
        assertEquals("0.55 s, but too far to be sure", AlertLevel.NONE, last(put(Kind.CAR, 0.5f), 11, 10));
        l.tracker.clear();
        assertEquals(AlertLevel.DANGER, last(put(Kind.CAR, 0.5f), 9.9f, 10));
    }

    @Test
    public void whatIsBesideCrossesOrDrivesAwayDoesNotCount() {
        Track beside = put(Kind.TRUCK, 0.3f);
        assertEquals("in the next lane", AlertLevel.NONE, last(beside, 4, 10));
        l.tracker.clear();
        Track out = put(Kind.CAR, 0.5f);
        out.inWay = false;
        assertEquals(AlertLevel.NONE, last(out, 4, 10));
        l.tracker.clear();
        Track leaves = put(Kind.MOTORCYCLE, 0.5f);
        leaves.growth = -0.2f;
        assertEquals("it has just overtaken", AlertLevel.NONE, last(leaves, 4, 10));
        l.tracker.clear();
        Track crosses = put(Kind.CAR, 0.44f);
        for (int i = 0; i < 6; i++) {
            crosses.left += 0.05f;
            crosses.right += 0.05f;
            if (i > 0) assertEquals(AlertLevel.NONE, look(crosses, 2));
            else look(crosses, 2);
        }
        l.tracker.clear();
        assertEquals("nobody follows a person", AlertLevel.NONE, last(put(Kind.PERSON, 0.5f), 4, 10));
    }

    @Test
    public void onlyWhatIsReallySeenCounts() {
        Track t = put(Kind.CAR, 0.5f);
        t.confirmed = false;
        assertEquals(AlertLevel.NONE, last(t, 4, 10));
        t.confirmed = true;
        assertEquals("no place", AlertLevel.NONE, last(t, Float.NaN, 10));
        last(t, 4, 5);
        t.matched = false;
        t.gap = Float.NaN;
        assertEquals("one look misses it", AlertLevel.DANGER, l.objects(STEP));
        for (int i = 0; i < 6; i++) l.objects(STEP);
        assertEquals("gone", AlertLevel.NONE, l.level);
    }

    @Test
    public void onePlaceThatJumpsChangesNothing() {
        Track t = put(Kind.CAR, 0.5f);
        last(t, 9, 5);
        for (int i = 0; i < 60; i++) assertEquals(AlertLevel.WARNING, look(t, i % 6 == 5 ? 14.5f : 9));
        l.tracker.clear();
        l.feature.reset(l.sight.source.id);
        t = put(Kind.CAR, 0.5f);
        look(t, 4);
        look(t, 4);
        assertEquals("nor does it begin with it", AlertLevel.NONE, look(t, 9));
        look(t, 4);
        assertEquals(AlertLevel.DANGER, look(t, 4));
        l.now += 2000;
        l.sight.keepMs = 4000;
        assertEquals("after a long time one look is enough", AlertLevel.NONE, look(t, 14.5f));
    }

    /** The growth shakes a bit also behind one who keeps his distance. */
    @Test
    public void aLookThatSeemsToDriveAwayOnlyStopsTheTime() {
        Track t = put(Kind.MOTORCYCLE, 0.5f);
        int alerts = 0;
        for (int i = 0; i < 30; i++) {
            t.growth = i % 3 == 2 ? -0.11f : 0;
            if (look(t, 4) == AlertLevel.DANGER) alerts++;
        }
        assertTrue("" + alerts, alerts >= 24);
    }

    /** The tracker gives the same vehicle a new number now and then, and is not sure of it at the first look. */
    @Test
    public void aNewNumberDoesNotBeginAgain() {
        l.sight.keepMs = 900;
        for (int every = 2; every <= 4; every++) {
            l.tracker.clear();
            l.feature.reset(l.sight.source.id);
            Track t = null;
            for (int i = 0; i < 24; i++) {
                if (i % every == 0) {
                    l.tracker.clear();
                    // The place is never quite the same.
                    t = put(i % 2 == 0 ? Kind.VAN : Kind.VEHICLE, i % 2 == 0 ? 0.5f : 0.54f);
                }
                t.confirmed = i % every != 0;
                t.calm();
                t.gap = i % 2 == 0 ? 4 : 4.6f;
                t.lastMs = l.now + 600;
                AlertLevel a = l.objects(600);
                if (i == 0) assertEquals(AlertLevel.NONE, a);
                if (i >= 5) assertEquals("new after " + every + ", look " + i, AlertLevel.DANGER, a);
                if (!t.confirmed) assertEquals("nothing is said about it", AlertLevel.NONE, t.level);
            }
        }
    }

    @Test
    public void whoComesInBetweenHasHisOwnTime() {
        last(put(Kind.CAR, 0.5f), 9, 3);
        l.tracker.clear();
        Track in = put(Kind.MOTORCYCLE, 0.5f);
        in.confirmed = false;
        assertEquals("not sure, and somebody else", AlertLevel.NONE, look(in, 4));
        in.confirmed = true;
        assertEquals(AlertLevel.NONE, last(in, 4, 3));
        assertEquals(AlertLevel.DANGER, look(in, 4));
    }

    @Test
    public void besideTheMiddleALittleMoreIsAllowedToWhoWasThere() {
        // 4.25 m * tan(0.084 * 3.5) is 1.29 m.
        assertEquals(AlertLevel.NONE, last(put(Kind.CAR, 0.584f), 4, 10));
        l.tracker.clear();
        Track t = put(Kind.CAR, 0.55f);
        look(t, 4);
        t.left += 0.034f;
        t.right += 0.034f;
        assertEquals(AlertLevel.NONE, last(t, 4, 2));
        assertEquals("the time went on", AlertLevel.DANGER, last(t, 4, 2));
    }

    @Test
    public void onlyTheMeasuredPictureHasMetres() {
        SourceConfig s = SourceConfig.recorder(Place.FRONT);
        assertTrue(l.feature.linesReady(s));
        s.laid = true;
        assertFalse(l.feature.linesReady(s));
    }
}
