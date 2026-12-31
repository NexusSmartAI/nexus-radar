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
import com.hadesvault.radar.core.detect.Tracker;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import org.junit.Test;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

/** The model features with made-up tracks. */
public class TrackFeaturesTest {
    private static final long STEP = 100;

    /** Lets a car ahead grow around its middle. sideways: movement of the middle in widths per second. */
    private static AlertLevel closing(Kind kind, float kmh, float growth, float sideways) {
        Look l = new Look(new ClosingIn(), Place.FRONT, kmh);
        Track t = l.put(1, kind, 0.45f, 0.5f, 0.55f, 0.62f);
        AlertLevel most = AlertLevel.NONE;
        for (int i = 1; i <= 8; i++) {
            float half = 0.05f * (float) Math.exp(growth * i * STEP / 1000f);
            float x = 0.5f + sideways * i * STEP / 1000f;
            l.move(t, x - half, 0.6f - half, x + half, 0.6f + half * 0.6f, growth, STEP);
            AlertLevel now = l.objects(STEP);
            if (now.compareTo(most) > 0) most = now;
        }
        assertEquals(most, t.level);
        return most;
    }

    @Test
    public void closingInCountsTheBrakingNeeded() {
        assertEquals("same speed", AlertLevel.NONE, closing(Kind.CAR, 80, 0, 0));
        assertEquals("ordinary braking from 50", AlertLevel.NONE, closing(Kind.CAR, 50, 0.4f, 0));
        assertEquals("ordinary braking at 25", AlertLevel.NONE, closing(Kind.CAR, 25, 0.8f, 0));
        assertEquals(AlertLevel.WARNING, closing(Kind.CAR, 50, 0.6f, 0));
        assertEquals(AlertLevel.DANGER, closing(Kind.CAR, 50, 0.9f, 0));
        assertEquals("far away in time", AlertLevel.NONE, closing(Kind.CAR, 130, 0.25f, 0));
        assertEquals("nearly there at any speed", AlertLevel.DANGER, closing(Kind.CAR, 21, 1.4f, 0));
        assertEquals("a person counts more", AlertLevel.WARNING, closing(Kind.PERSON, 50, 0.45f, 0));
        assertEquals("goes away", AlertLevel.NONE, closing(Kind.CAR, 50, -0.9f, 0));
    }

    @Test
    public void parkedCarThatIsPassedDoesNotCount() {
        assertEquals(AlertLevel.NONE, closing(Kind.CAR, 50, 0.9f, 0.25f));
        assertEquals(AlertLevel.NONE, closing(Kind.CAR, 50, 0.9f, -0.25f));
    }

    @Test
    public void closingInNeedsASecondLookAndTheOwnWay() {
        Look l = new Look(new ClosingIn(), Place.FRONT, 80);
        Track t = l.put(1, Kind.CAR, 0.4f, 0.4f, 0.6f, 0.7f);
        t.growth = 1.5f;
        assertEquals(AlertLevel.NONE, l.objects(STEP));
        assertEquals(AlertLevel.NONE, l.objects(STEP));
        assertEquals(AlertLevel.DANGER, l.objects(200));
        assertEquals(Kind.CAR, l.kind);
        t.confirmed = false;
        assertEquals(AlertLevel.NONE, l.objects(STEP));
        t.confirmed = true;
        t.left = 0;
        t.right = 0.15f;
        for (int i = 0; i < 10; i++) assertEquals("beside the way", AlertLevel.NONE, l.objects(STEP));
    }

    @Test
    public void timeGapClasses() {
        Look l = new Look(new TooClose(), Place.FRONT, 72);
        assertFalse(l.feature.linesReady(l.source));
        l.source.straight = true;
        l.source.horizon = 40;
        l.source.markRow = 90;
        assertTrue(l.feature.linesReady(l.source));
        // 20 m/s, metres = 2.5 / (bottom - 0.4)
        assertEquals(0.5f, TooClose.gap(0.65f, l.source, 72), 0.01f);
        assertEquals(Float.NaN, TooClose.gap(0.41f, l.source, 72), 0);
        assertEquals(AlertLevel.NONE, TooClose.level(Float.NaN));
        assertEquals(AlertLevel.NONE, gap(l, 0.52f));
        assertEquals(AlertLevel.NOTICE, gap(l, 0.58f));
        assertNull(l.kind);
        assertEquals(AlertLevel.WARNING, gap(l, 0.7f));
        assertEquals("one jump of the box", AlertLevel.WARNING, gap(l, 0.7f));
    }

    private static AlertLevel gap(Look l, float bottom) {
        l.tracker.clear();
        l.put(Math.round(bottom * 1000), Kind.CAR, 0.4f, 0.3f, 0.6f, bottom);
        for (int i = 0; i < 10; i++) assertEquals("not at once", AlertLevel.NONE, l.objects(STEP));
        for (int i = 0; i < 10; i++) l.objects(STEP);
        return l.level;
    }

    @Test
    public void doorWarnsLoudlyOnlyWhenParking() {
        assertEquals(AlertLevel.NOTICE, door(Kind.BICYCLE, 0.3f, Motion.Choice.NONE));
        assertEquals(AlertLevel.WARNING, door(Kind.BICYCLE, 0.3f, Motion.Choice.PARKING));
        assertEquals(AlertLevel.DANGER, door(Kind.BICYCLE, 0.9f, Motion.Choice.PARKING));
        assertEquals("goes away", AlertLevel.NONE, door(Kind.CAR, -0.4f, Motion.Choice.PARKING));
        assertEquals("parked", AlertLevel.NONE, door(Kind.CAR, 0.05f, Motion.Choice.PARKING));
        assertEquals("moves up in the queue", AlertLevel.NONE, door(Kind.VEHICLE, 0.2f, Motion.Choice.NONE));
        assertEquals("perhaps a motorcycle", AlertLevel.NOTICE, door(Kind.VEHICLE, 0.25f, Motion.Choice.NONE));
        assertEquals(AlertLevel.NOTICE, door(Kind.VEHICLE_OR_CYCLE, 0.2f, Motion.Choice.NONE));
        assertEquals(AlertLevel.WARNING, door(Kind.VEHICLE, 0.2f, Motion.Choice.PARKING));
        assertEquals("not a vehicle", AlertLevel.NONE, door(Kind.PERSON, 0.5f, Motion.Choice.PARKING));
    }

    private static AlertLevel door(Kind kind, float growth, Motion.Choice choice) {
        Look l = new Look(new DoorOpening(), Place.LEFT, 0).choose(choice);
        l.put(1, kind, 0.3f, 0.4f, 0.5f, 0.75f).growth = growth;
        assertEquals(AlertLevel.NONE, l.objects(STEP));
        for (int i = 0; i < 5; i++) l.objects(STEP);
        return l.level;
    }

    @Test
    public void blindSpotOnlyForVehiclesThatStay() {
        assertEquals(AlertLevel.NOTICE, beside(Kind.CAR, 0.02f, 0.5f));
        assertEquals(AlertLevel.NOTICE, beside(Kind.MOTORCYCLE, -0.05f, 0.5f));
        assertEquals("parked or oncoming", AlertLevel.NONE, beside(Kind.CAR, 0.45f, 0.5f));
        assertEquals("far", AlertLevel.NONE, beside(Kind.CAR, 0, 0.12f));
        assertEquals(AlertLevel.NONE, beside(Kind.PERSON, 0, 0.5f));
    }

    private static AlertLevel beside(Kind kind, float speed, float size) {
        Look l = new Look(new BlindSpot(), Place.LEFT, 60);
        float x = speed > 0.2f ? 0.1f : 0.4f;
        Track t = l.put(1, kind, x, 0.9f - size, x + size / 2, 0.9f);
        AlertLevel most = AlertLevel.NONE;
        for (int i = 1; i <= 15; i++) {
            float at = x + speed * i * STEP / 1000f;
            l.move(t, at, 0.9f - size, at + size / 2, 0.9f, 0, STEP);
            if (l.objects(STEP).compareTo(most) > 0) most = l.level;
        }
        return most;
    }

    /** Test help: a queue with one car ahead. */
    private static final class Queue {
        final Look l = new Look(new AheadDroveOff(), Place.FRONT, 0);
        final Track car = l.put(1, Kind.CAR, 0.3f, 0.4f, 0.7f, 0.85f);

        void stand(int seconds) {
            for (int i = 0; i < seconds * 10; i++) assertEquals(AlertLevel.NONE, l.objects(STEP));
        }

        AlertLevel drive() {
            for (int i = 1; i <= 20; i++) {
                float half = 0.2f * (float) Math.exp(-0.05f * i);
                l.move(car, 0.5f - half, 0.4f, 0.5f + half, 0.4f + 0.45f * half / 0.2f, -0.5f, STEP);
                l.objects(STEP);
            }
            return l.level;
        }
    }

    @Test
    public void carAheadDroveOff() {
        Queue q = new Queue();
        q.stand(4);
        assertEquals("never with a tone", AlertLevel.NOTICE, q.drive());
        assertNull(q.l.kind);
        q.l.objects(6000);
        assertEquals("ends", AlertLevel.NONE, q.l.level);
    }

    @Test
    public void carAheadStaysSilentWhenUnsure() {
        Queue shortStop = new Queue();
        shortStop.stand(1);
        assertEquals(AlertLevel.NONE, shortStop.drive());

        Queue vanished = new Queue();
        vanished.stand(4);
        vanished.l.tracker.clear();
        vanished.stand(2);

        Queue person = new Queue();
        person.stand(4);
        person.l.put(2, Kind.PERSON, 0.45f, 0.5f, 0.55f, 0.9f).confirmed = false;
        assertEquals("somebody is on the way", AlertLevel.NONE, person.drive());
    }

    @Test
    public void crossingTraffic() {
        assertEquals("comes from the left", AlertLevel.WARNING, cross(0.05f, 0.12f, 0.2f, false));
        assertEquals("large and nearly there", AlertLevel.DANGER, cross(0.05f, 0.25f, 0.4f, false));
        assertEquals("standing", AlertLevel.NONE, cross(0.4f, 0, 0.4f, false));
        assertEquals("goes away to the side", AlertLevel.NONE, cross(0.05f, -0.1f, 0.2f, false));
        assertEquals("everything turns with the car", AlertLevel.NONE, cross(0.05f, 0.12f, 0.2f, true));
    }

    /** @param turning the background moves with the object */
    private static AlertLevel cross(float left, float speed, float size, boolean turning) {
        Look l = new Look(new CrossTraffic(), Place.REAR, 5).choose(Motion.Choice.REVERSING);
        Track t = l.put(1, Kind.CAR, left, 0.8f - size, left + size / 2, 0.8f);
        l.sight.objects = l.tracker;
        AlertLevel most = AlertLevel.NONE;
        for (int i = 1; i <= 10; i++) {
            float at = left + speed * i * STEP / 1000f;
            l.move(t, at, 0.8f - size, at + size / 2, 0.8f, 0, STEP);
            int shift = turning ? Math.round(speed * i * STEP / 1000f * Canvas.W) : 0;
            l.picture(Canvas.yard(i, shift, 0).noise(3).bytes(), STEP);
            if (l.level.compareTo(most) > 0) most = l.level;
        }
        return most;
    }

    @Test
    public void sideShiftMeasuresTurningAndIgnoresNoise() {
        SideShift s = new SideShift();
        Look none = new Look(new CrossTraffic(), Place.REAR, 5);
        s.look(Canvas.yard(1, 0, 0).noise(4).bytes(), none.tracker, 0);
        assertEquals(0, s.look(Canvas.yard(2, 0, 0).noise(4).bytes(), none.tracker, 100), 0.04f);
        assertEquals(0.25f, s.look(Canvas.yard(3, 8, 0).noise(4).bytes(), none.tracker, 200), 0.04f);
        assertEquals(-0.5f, s.look(Canvas.yard(4, -8, 0).noise(4).bytes(), none.tracker, 300), 0.04f);
        for (int i = 0; i < 20; i++) {
            assertEquals("no detail", 0, s.look(new Canvas(i).flat(30).noise(12).bytes(), none.tracker, 400 + i * 100), 0);
        }
    }

    @Test
    public void queueAroundTheStandingCarIsSilent() {
        assertEquals(AlertLevel.NOTICE, close(Kind.CAR, 0, 0, Place.FRONT));
        assertEquals("comes nearer", AlertLevel.DANGER, close(Kind.CAR, 0, 0.4f, Place.FRONT));
        assertEquals("while driving slowly", AlertLevel.WARNING, close(Kind.CAR, 8, 0, Place.FRONT));
        assertEquals(AlertLevel.DANGER, close(Kind.PERSON, 0, 0, Place.FRONT));
    }

    @Test
    public void topViewKnowsNoSizesAndNotTheOwnCar() {
        assertEquals("own car", AlertLevel.NONE, close(Kind.CAR, 8, 0, Place.TOP));
        Look l = new Look(new CloseObjects(), Place.TOP, 8);
        l.put(1, Kind.PERSON, 0.1f, 0.1f, 0.15f, 0.2f);
        assertEquals("above the zone too", AlertLevel.WARNING, l.objects(STEP));
        l.tracker.clear();
        l.put(2, Kind.CAR, 0.1f, 0.1f, 0.3f, 0.6f);
        assertEquals(AlertLevel.NOTICE, l.objects(STEP));
    }

    private static AlertLevel close(Kind kind, float kmh, float growth, Place place) {
        Look l = new Look(new CloseObjects(), place, kmh);
        l.put(1, kind, 0.3f, 0.3f, 0.7f, 0.95f).growth = growth;
        return l.objects(STEP);
    }

    @Test
    public void lowObstacle() {
        // Test double: the cat stands for a cone, which the detector does not know yet.
        Look l = new Look(new LowObstacle(EnumSet.of(Kind.CAT)), Place.REAR, 5);
        l.put(1, Kind.PERSON, 0.45f, 0.5f, 0.55f, 0.9f);
        l.objects(STEP);
        assertEquals("another feature's work", AlertLevel.NONE, l.objects(1000));
        Track t = l.put(2, Kind.CAT, 0.48f, 0.5f, 0.52f, 0.6f);
        assertEquals(AlertLevel.NONE, l.objects(STEP));
        assertEquals(AlertLevel.NOTICE, l.objects(600));
        l.move(t, 0.48f, 0.7f, 0.52f, 0.85f, 0, STEP);
        assertEquals(AlertLevel.WARNING, l.objects(STEP));
    }

    @Test
    public void onlyFinishedFeaturesAreListed() {
        Set<FeatureId> ids = new HashSet<>();
        for (Feature f : Features.create()) ids.add(f.id());
        Set<FeatureId> expected = EnumSet.allOf(FeatureId.class);
        expected.remove(FeatureId.TIRED_DRIVER);
        if (LowObstacle.known().isEmpty()) expected.remove(FeatureId.LOW_OBSTACLE);
        assertEquals(expected, ids);
    }

    @Test
    public void memoryForgetsAfterAGapAndOnReset() {
        TrackMemory m = new TrackMemory();
        Look l = new Look(new BlindSpot(), Place.LEFT, 60);
        Track t = l.put(7, Kind.CAR, 0.1f, 0.4f, 0.3f, 0.8f);
        assertFalse(m.of("a", t, Tracker.KEEP_MS).lasts(true, 0, 0));
        assertTrue(m.of("a", t, Tracker.KEEP_MS).lasts(true, 50, 0));
        l.move(t, 0.3f, 0.4f, 0.5f, 0.8f, 0, 200);
        assertTrue(m.of("a", t, Tracker.KEEP_MS).speed() > 0.3f);
        assertEquals("sources are separate", 0, m.of("b", t, Tracker.KEEP_MS).speed(), 0);
        l.move(t, 0.9f, 0.4f, 1, 0.8f, 0, 5000);
        assertEquals(0, m.of("a", t, Tracker.KEEP_MS).speed(), 0);
        m.reset("a");
        assertFalse(m.of("a", t, Tracker.KEEP_MS).lasts(true, 9000, 0));
    }

    @Test
    public void plainWordsCountLikeTheirGroup() {
        assertEquals(closing(Kind.CAR, 50, 0.45f, 0), closing(Kind.VEHICLE, 50, 0.45f, 0));
        assertEquals("it can be a motorcycle", closing(Kind.MOTORCYCLE, 50, 0.45f, 0), closing(Kind.VEHICLE_OR_CYCLE, 50, 0.45f, 0));
        assertEquals(AlertLevel.WARNING, closing(Kind.ANIMAL, 50, 0.45f, 0));
    }

    @Test
    public void signsAndThingsWithoutANameNeverWarn() {
        for (Feature f : Features.create()) {
            for (Kind k : new Kind[]{Kind.OBJECT, Kind.ROAD_SIGN, Kind.TRAFFIC_LIGHT, Kind.STOP_SIGN}) {
                for (Place p : SourceConfig.RECORDER_PLACES) {
                    Look l = new Look(f, p, 5);
                    l.put(1, k, 0.3f, 0.3f, 0.7f, 0.95f).growth = 1.5f;
                    for (int i = 0; i < 5; i++) assertEquals(f.id() + " " + k, AlertLevel.NONE, l.objects(400));
                }
            }
        }
    }
}
