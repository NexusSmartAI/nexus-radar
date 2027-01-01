/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import static org.junit.Assert.assertEquals;

import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.PostProcessTest;
import com.hadesvault.radar.core.detect.Track;
import com.hadesvault.radar.core.detect.Tracker;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import org.junit.Test;

/** What a place in metres may change in an alert. See ApproachAlertTest for things that really come. */
public class InMetresTest {
    private static final long STEP = 500;
    private final CloseObjects feature = new CloseObjects();
    private final Tracker tracker = new Tracker();
    private final Sight sight = new Sight();
    private long now = 10_000;

    public InMetresTest() {
        place(Place.FRONT);
        sight.objects = tracker;
        drive(8);
    }

    private void place(Place p) {
        sight.source = SourceConfig.recorder(p);
    }

    private void drive(float kmh) {
        sight.motion = new Motion(kmh, Motion.Choice.NONE);
    }

    /** Big and low in the middle of the picture, 2 m away beside the way, and seen for some time. */
    private Track near(Kind k) {
        Track t = put(k, 0.4f, 0.5f);
        t.grows = true;
        t.hits = 5;
        return t;
    }

    private Track put(Kind k, float left, float high) {
        Track t = tracker.tracks[tracker.count++];
        t.begin(tracker.count, k, box(left, high), now);
        t.kind = k;
        t.confirmed = true;
        metres(t, 2, Float.POSITIVE_INFINITY, 0);
        return t;
    }

    /** With the box of a car: wider than any two-wheeler from before or behind. */
    private Track wide(float high) {
        Track t = put(Kind.VEHICLE, 0.4f, high);
        t.left -= 0.2f;
        t.right += 0.2f;
        return t;
    }

    private static Detection box(float left, float high) {
        return PostProcessTest.d(0, 0.9f, left, 0.9f - high, left + 0.2f, 0.9f);
    }

    private static void metres(Track t, float gap, float reach, float brake) {
        t.gap = gap;
        t.reach = reach;
        t.brake = brake;
    }

    /** So it is for the side of a bus that hangs above the road: it can be near, and then the picture counts. */
    @Test
    public void whatCanBeNearerThanItsPlaceKeepsItsAlert() {
        place(Place.LEFT);
        Track t = near(Kind.VEHICLE);
        metres(t, 1.2f, Float.POSITIVE_INFINITY, 0);
        assertEquals(AlertLevel.NONE, seen(t));
        metres(t, 1.2f, Float.NaN, 0);
        assertEquals(AlertLevel.WARNING, seen(t));
    }

    /** One more look that sees it. */
    private AlertLevel seen(Track t) {
        now += STEP;
        t.lastMs = now;
        return look(t);
    }

    private AlertLevel look(Track t) {
        sight.now = now;
        t.calm();
        AlertLevel[] told = {AlertLevel.NONE};
        feature.look(sight, (level, kind, id) -> told[0] = level);
        assertEquals("the drawing shows what is told", told[0], t.level);
        return told[0];
    }

    @Test
    public void neighboursInAQueueGiveNoAlert() {
        for (Place p : SourceConfig.RECORDER_PLACES) {
            for (Kind k : new Kind[]{Kind.VEHICLE, Kind.CAR, Kind.BUS, Kind.TRUCK, Kind.VAN, Kind.THREE_WHEELER}) {
                for (float kmh : new float[]{0, 8, 14}) {
                    tracker.clear();
                    place(p);
                    drive(kmh);
                    assertEquals(k + " at " + kmh, AlertLevel.NONE, seen(near(k)));
                }
            }
        }
    }

    /** Beside the car a moment later. In a queue the same thing could come closer and stay. */
    @Test
    public void fasterThanInAQueueTheNextLaneGivesNoAlert() {
        for (Place p : SourceConfig.RECORDER_PLACES) {
            tracker.clear();
            place(p);
            drive(20);
            Track t = near(Kind.CAR);
            t.growth = 0.5f;
            assertEquals(p.name(), AlertLevel.NONE, seen(t));
            t.inWay = true;
            assertEquals("in the own way", AlertLevel.WARNING, atLeast(seen(t)));
            t.inWay = false;
            metres(t, 0.2f, Float.POSITIVE_INFINITY, 0);
            assertEquals("touches", AlertLevel.WARNING, atLeast(seen(t)));
            metres(t, 2, 1.5f, 2);
            assertEquals("will touch", AlertLevel.WARNING, seen(t));
            tracker.clear();
            t = near(Kind.MOTORCYCLE);
            assertEquals("has no protection", AlertLevel.WARNING, atLeast(seen(t)));
        }
    }

    /** A two-wheeler is often called "vehicle" at first. */
    @Test
    public void aNarrowOneVeryNearCanBeATwoWheeler() {
        for (Place p : new Place[]{Place.FRONT, Place.LEFT, Place.RIGHT}) {
            for (float kmh : new float[]{14, 16, 21}) {
                tracker.clear();
                place(p);
                drive(kmh);
                Track t = put(Kind.VEHICLE, 0.4f, 0.7f);
                t.grows = true;
                t.growth = 0.5f;
                metres(t, 0.8f, Float.POSITIVE_INFINITY, 0);
                assertEquals(p + " at " + kmh, AlertLevel.WARNING, atLeast(seen(t)));
                if (kmh < 15) continue;
                t.left -= 0.3f;
                t.right += 0.3f;
                assertEquals("a car", AlertLevel.NONE, seen(t));
            }
        }
    }

    private static AlertLevel atLeast(AlertLevel l) {
        return l == AlertLevel.DANGER ? AlertLevel.WARNING : l;
    }

    @Test
    public void onlyAPlaceInMetresLowers() {
        Track t = near(Kind.CAR);
        sight.source.laid = true;
        assertEquals("another camera", AlertLevel.WARNING, seen(t));
        sight.source.laid = false;
        assertEquals(AlertLevel.NONE, seen(t));
        t.noPlace();
        assertEquals("no place that fits", AlertLevel.WARNING, seen(t));
    }

    @Test
    public void whatMovesAtAnUnknownSpeedIsNotLowered() {
        for (float kmh : new float[]{0, 8}) {
            tracker.clear();
            drive(kmh);
            Track t = near(Kind.VEHICLE);
            metres(t, 2, Float.NaN, Float.NaN);
            assertEquals("as the picture says", kmh == 0 ? AlertLevel.NOTICE : AlertLevel.WARNING, seen(t));
            metres(t, 2, Float.POSITIVE_INFINITY, 0);
            assertEquals("known again", AlertLevel.NONE, seen(t));
        }
    }

    @Test
    public void whatComesNearerInThePictureIsNotLowered() {
        for (float kmh : new float[]{0, 8}) {
            tracker.clear();
            drive(kmh);
            Track t = near(Kind.VEHICLE);
            // Its speed in metres is held at nothing while the own car stands, so the picture decides.
            t.growth = 0.25f;
            assertEquals(AlertLevel.WARNING, seen(near(Kind.VEHICLE), t));
        }
    }

    /** The second one is asked. */
    private AlertLevel seen(Track calm, Track t) {
        now += STEP;
        calm.lastMs = t.lastMs = now;
        sight.now = now;
        calm.calm();
        t.calm();
        feature.look(sight, (level, kind, id) -> { });
        assertEquals("the other one", AlertLevel.NONE, calm.level);
        return t.level;
    }

    @Test
    public void almostTouchingWhileDrivingIsNotLowered() {
        Track t = near(Kind.CAR);
        metres(t, 0.2f, Float.POSITIVE_INFINITY, 0);
        assertEquals(AlertLevel.WARNING, seen(t));
        drive(0);
        assertEquals("both stand", AlertLevel.NONE, seen(t));
    }

    @Test
    public void withoutASpeedParkingAndBackwardsNothingIsLowered() {
        Track t = near(Kind.CAR);
        sight.motion = Motion.UNKNOWN;
        assertEquals(AlertLevel.WARNING, seen(t));
        for (Motion.Choice c : new Motion.Choice[]{Motion.Choice.PARKING, Motion.Choice.REVERSING}) {
            sight.motion = new Motion(5, c);
            assertEquals(c.name(), AlertLevel.WARNING, seen(t));
        }
        drive(5);
        sight.backwards = true;
        assertEquals("the car says that it reverses", AlertLevel.WARNING, seen(t));
    }

    @Test
    public void whoHasNoProtectionIsNeverLowered() {
        for (Kind k : Kind.values()) {
            if (!k.vulnerable) continue;
            for (float kmh : new float[]{0, 8}) {
                for (float high : new float[]{0.2f, 0.4f, 0.8f}) {
                    for (float gap : new float[]{0.2f, 1.5f, 5, Float.NaN}) {
                        tracker.clear();
                        drive(kmh);
                        Track t = put(k, 0.4f, high);
                        t.grows = true;
                        metres(t, gap, Float.POSITIVE_INFINITY, 0);
                        AlertLevel old = AlertRules.level(t, sight.source.zone());
                        assertEquals(k + " " + high + " " + gap, true, seen(t).compareTo(old) >= 0);
                    }
                }
            }
        }
    }

    @Test
    public void whatWillTouchIsAnAlertAlsoWhenThePictureSaysNothing() {
        Track t = near(Kind.CAR);
        metres(t, 3, 1.5f, 1.4f);
        assertEquals("a usual stop behind another car", AlertLevel.NONE, seen(t));
        metres(t, 3, 1.5f, 2);
        assertEquals(AlertLevel.WARNING, seen(t));
        metres(t, 1, 0.5f, 4);
        assertEquals("only its place says so, and that can jump", AlertLevel.WARNING, seen(t));
        t.growth = 0.25f;
        assertEquals(AlertLevel.DANGER, seen(t));
        drive(0);
        assertEquals("somebody rolls into the standing car", AlertLevel.DANGER, seen(t));
    }

    @Test
    public void aPersonBesideTheMovingCar() {
        place(Place.LEFT);
        Track t = put(Kind.PERSON, 0.02f, 0.1f);
        assertEquals("small, and 2 m away", AlertLevel.NOTICE, seen(t));
        metres(t, 1.5f, Float.POSITIVE_INFINITY, 0);
        assertEquals(AlertLevel.WARNING, seen(t));
        drive(0);
        assertEquals("beside the waiting car", AlertLevel.NOTICE, seen(t));
        t.inWay = true;
        assertEquals("before it", AlertLevel.WARNING, seen(t));
    }

    @Test
    public void aCalculatedPlaceNeitherStartsNorEndsAnAlert() {
        Track t = near(Kind.CAR);
        assertEquals(AlertLevel.NONE, seen(t));
        t.noPlace();
        now += STEP;
        assertEquals("this look has not found it", AlertLevel.NONE, look(t));
        metres(t, 3, 1.5f, 2);
        assertEquals(AlertLevel.WARNING, seen(t));
        t.noPlace();
        now += STEP;
        assertEquals(AlertLevel.WARNING, look(t));
    }

    /** Somebody on foot is sometimes taken for a vehicle, and does not get bigger when he comes from the side. */
    @Test
    public void whatComesFromTheSideIntoTheWayIsNotLowered() {
        for (int side = -1; side <= 1; side += 2) {
            tracker.clear();
            float left = side < 0 ? 0.1f : 0.7f;
            drive(side < 0 ? 8 : 20);
            Track t = put(Kind.VEHICLE, left, 0.5f);
            t.grows = true;
            seen(t);
            for (int i = 0; i < 3; i++) {
                left -= side * 0.08f;
                t.left = left;
                t.right = left + 0.2f;
                seen(t);
            }
            assertEquals("side " + side, AlertLevel.WARNING, t.level);
        }
    }

    @Test
    public void oneLookIsEnoughForAThingAtADistanceOnly() {
        assertEquals(AlertLevel.NONE, seen(wide(0.5f)));
        tracker.clear();
        Track t = wide(0.5f);
        t.gap = 0.8f;
        assertEquals("very near", AlertLevel.WARNING, seen(t));
        tracker.clear();
        t = wide(0.5f);
        t.inWay = true;
        assertEquals("the own car is there in a second", AlertLevel.WARNING, seen(t));
    }

    /** A two-wheeler that is called a vehicle, seen for the first time close beside the car: nobody knows yet that it goes past. */
    @Test
    public void aNewNarrowBoxKeepsItsAlert() {
        assertEquals("as narrow as a two-wheeler", AlertLevel.WARNING, seen(put(Kind.VEHICLE, 0.4f, 0.5f)));
        tracker.clear();
        Track t = put(Kind.VEHICLE, 0.4f, 0.5f);
        t.gap = 3.5f;
        assertEquals("far enough", AlertLevel.NONE, seen(t));
        tracker.clear();
        assertEquals("known not to come nearer", AlertLevel.NONE, seen(near(Kind.VEHICLE)));
        tracker.clear();
        drive(0);
        assertEquals("the own car stands", AlertLevel.NONE, seen(put(Kind.VEHICLE, 0.4f, 0.5f)));
        drive(8);
        place(Place.LEFT);
        tracker.clear();
        assertEquals("on a side it is seen in its length", AlertLevel.WARNING, seen(wide(0.6f)));
    }

    /** One camera calls it a vehicle, the others have seen a motorcycle. */
    @Test
    public void whatAnotherCameraKnowsAsATwoWheelerIsNotLowered() {
        for (Kind k : new Kind[]{Kind.VEHICLE, Kind.CAR}) {
            for (float kmh : new float[]{0, 8}) {
                tracker.clear();
                drive(kmh);
                Track t = near(k);
                t.unprotected = true;
                sight.source.laid = true;
                AlertLevel old = seen(t);
                sight.source.laid = false;
                assertEquals("as the picture alone: " + k + " " + kmh, true, old != AlertLevel.NONE && seen(t).compareTo(old) >= 0);
                t.noPlace();
                assertEquals("goes with the place", false, t.unprotected);
            }
        }
    }

    /** Its growth is smoothed and shows only a part at the second look. */
    @Test
    public void whatCutsInCloseAheadIsNotLowered() {
        Track t = near(Kind.CAR);
        t.growth = 0.12f;
        assertEquals("beside the way", AlertLevel.NONE, seen(t));
        t.inWay = true;
        assertEquals(AlertLevel.WARNING, seen(t));
        t.growth = 0;
        assertEquals("the car ahead in a queue", AlertLevel.NONE, seen(t));
    }

    /** What comes fast is a new thing for the tracker at each look, and would never have a growth. */
    @Test
    public void aNewThingInThePlaceOfASmallerOneHasComeNearer() {
        Track small = put(Kind.VEHICLE, 0.4f, 0.1f);
        small.grows = true;
        seen(small);
        small.matched = false;
        now += STEP;
        Track big = wide(0.5f);
        look(big, small);
        assertEquals(AlertLevel.WARNING, big.level);
        // Beside one that is still followed, a new one is only a new one.
        small.matched = true;
        look(big, small);
        assertEquals(AlertLevel.NONE, big.level);
    }

    private void look(Track... all) {
        for (Track t : all) t.calm();
        sight.now = now;
        feature.look(sight, (level, kind, id) -> { });
    }
}
