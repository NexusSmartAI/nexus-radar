/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import static org.junit.Assert.assertEquals;

import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.Track;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class FeatureGateTest {
    private final FeatureGate.Facts f = new FeatureGate.Facts();
    private final SourceConfig rear = new SourceConfig("cam:0");
    private boolean on = true;
    private boolean broken;

    public FeatureGateTest() {
        f.running = true;
        f.motion = new Motion(5, Motion.Choice.NONE);
        rear.place = Place.REAR;
        rear.checked = true;
        f.sources = Collections.singletonList(rear);
        f.live = Collections.singletonList("cam:0");
    }

    /** Test double; says only which feature it is. */
    private static Feature fake(FeatureId id, boolean lines) {
        return new Feature() {
            @Override
            public FeatureId id() {
                return id;
            }

            @Override
            public void look(Sight sight, Hints out) {
            }

            @Override
            public boolean linesReady(SourceConfig s) {
                return lines;
            }
        };
    }

    private String status(FeatureId id) {
        return FeatureGate.status(id, fake(id, true), on, broken, f).toString();
    }

    @Test
    public void slowDetectionIsNotCalledWorking() {
        f.modelTooSlow = true;
        assertEquals("WORKING/TOO_SLOW", status(FeatureId.CLOSE_OBJECTS));
        assertEquals("WORKING/NONE", status(FeatureId.PICTURE_LOST));
        f.motion = new Motion(50, Motion.Choice.NONE);
        assertEquals("WORKING/WAITS_FOR_SPEED", status(FeatureId.CLOSE_OBJECTS));
    }

    @Test
    public void saysWhatIsMissingFirst() {
        assertEquals("WORKING/NONE", status(FeatureId.CLOSE_OBJECTS));
        assertEquals("NOT_POSSIBLE/NOT_BUILT",
                FeatureGate.status(FeatureId.TIRED_DRIVER, null, true, false, f).toString());
        assertEquals("NEEDS_SETUP/NO_VIEW", status(FeatureId.LANE_LEAVING));
        assertEquals("NEEDS_SETUP/LINES_MISSING", FeatureGate.status(FeatureId.CLOSE_OBJECTS,
                fake(FeatureId.CLOSE_OBJECTS, false), true, false, f).toString());
        rear.checked = false;
        assertEquals("NEEDS_SETUP/VIEW_NOT_CHECKED", status(FeatureId.CLOSE_OBJECTS));
        on = false;
        assertEquals("STOPPED/SWITCHED_OFF", status(FeatureId.CLOSE_OBJECTS));
        f.noModel = true;
        assertEquals("NOT_POSSIBLE/NO_MODEL", status(FeatureId.CLOSE_OBJECTS));
    }

    @Test
    public void plainFeaturesWorkWithoutAModel() {
        f.noModel = true;
        assertEquals("WORKING/NONE", status(FeatureId.LENS));
        f.motion = Motion.UNKNOWN;
        assertEquals("WORKING/NONE", status(FeatureId.LENS));
        assertEquals("STOPPED/NO_SPEED", status(FeatureId.MOVED_NEAR));
    }

    @Test
    public void neverSaysWorkingWhenItIsNot() {
        f.live = Collections.emptyList();
        assertEquals("STOPPED/NO_PICTURE", status(FeatureId.CLOSE_OBJECTS));
        assertEquals("WORKING/NONE", status(FeatureId.PICTURE_LOST));
        f.modelLoading = true;
        assertEquals("STOPPED/STARTING", status(FeatureId.CLOSE_OBJECTS));
        f.modelLoading = false;
        f.modelOff = true;
        assertEquals("STOPPED/ENDED_THE_APP", status(FeatureId.CLOSE_OBJECTS));
        assertEquals("WORKING/NONE", status(FeatureId.PICTURE_LOST));
        broken = true;
        assertEquals("STOPPED/FAILED", status(FeatureId.PICTURE_LOST));
        f.running = false;
        assertEquals("STOPPED/NOT_RUNNING", status(FeatureId.CLOSE_OBJECTS));
    }

    private static SourceConfig at(String id, Place place) {
        SourceConfig c = new SourceConfig(id);
        c.place = place;
        c.checked = true;
        return c;
    }

    @Test
    public void saysWhichViewsAreNotWatched() {
        SourceConfig left = at("cam:1", Place.LEFT);
        SourceConfig front = at("cam:2", Place.FRONT);
        SourceConfig inside = at("cam:3", Place.INSIDE);
        f.sources = Arrays.asList(rear, left, front, inside);
        f.live = Arrays.asList("cam:0", "cam:1", "cam:2");
        assertEquals("other views do not matter", "WORKING/NONE", status(FeatureId.CLOSE_OBJECTS));
        f.live = Arrays.asList("cam:0", "cam:2");
        assertEquals("WORKING/NONE only [FRONT, REAR] not [LEFT]", status(FeatureId.CLOSE_OBJECTS));
        front.checked = false;
        assertEquals("WORKING/NONE only [REAR] not [FRONT, LEFT]", status(FeatureId.CLOSE_OBJECTS));
        assertEquals("losses are its work", "WORKING/NONE only [REAR, LEFT, INSIDE] not [FRONT]",
                status(FeatureId.PICTURE_LOST));
        f.motion = new Motion(50, Motion.Choice.NONE);
        assertEquals("WORKING/WAITS_FOR_SPEED only [REAR] not [FRONT, LEFT]", status(FeatureId.CLOSE_OBJECTS));
        f.live = Collections.emptyList();
        assertEquals("STOPPED/NO_PICTURE", status(FeatureId.CLOSE_OBJECTS));
    }

    @Test
    public void lanesWithoutLinesAreNotCalledWorking() {
        rear.place = Place.FRONT;
        rear.straight = true;
        rear.horizon = 45;
        f.motion = new Motion(80, Motion.Choice.NONE);
        assertEquals("WORKING/WAITS_FOR_LINES",
                FeatureGate.status(FeatureId.LANE_LEAVING, new LaneLeaving(), true, false, f).toString());
        f.motion = new Motion(20, Motion.Choice.NONE);
        assertEquals("WORKING/WAITS_FOR_SPEED",
                FeatureGate.status(FeatureId.LANE_LEAVING, new LaneLeaving(), true, false, f).toString());
    }

    @Test
    public void speedRanges() {
        Motion parking = Motion.UNKNOWN.withChoice(Motion.Choice.PARKING);
        Motion reversing = Motion.UNKNOWN.withChoice(Motion.Choice.REVERSING);
        assertEquals(Reason.NONE, FeatureGate.speed(FeatureId.CLOSE_OBJECTS, new Motion(15, Motion.Choice.NONE)));
        assertEquals(Reason.NONE, FeatureGate.speed(FeatureId.CLOSE_OBJECTS, new Motion(16, Motion.Choice.PARKING)));
        assertEquals(Reason.WAITS_FOR_SPEED,
                FeatureGate.speed(FeatureId.CLOSE_OBJECTS, new Motion(23, Motion.Choice.PARKING)));
        assertEquals(Reason.WAITS_FOR_SPEED, FeatureGate.speed(FeatureId.BLIND_SPOT, new Motion(5, Motion.Choice.NONE)));
        assertEquals(Reason.NO_SPEED, FeatureGate.speed(FeatureId.CLOSE_OBJECTS, Motion.UNKNOWN));
        assertEquals(Reason.NONE, FeatureGate.speed(FeatureId.CLOSE_OBJECTS, parking));
        assertEquals(Reason.NO_SPEED, FeatureGate.speed(FeatureId.BLIND_SPOT, parking));
        assertEquals("parking is not standing", Reason.NO_SPEED, FeatureGate.speed(FeatureId.DOOR_OPENING, parking));
        assertEquals(Reason.WAITS_FOR_REVERSING, FeatureGate.speed(FeatureId.CROSS_TRAFFIC, parking));
        assertEquals(Reason.NONE, FeatureGate.speed(FeatureId.CROSS_TRAFFIC, reversing));
        assertEquals("GPS does not know the direction", Reason.WAITS_FOR_REVERSING,
                FeatureGate.speed(FeatureId.CROSS_TRAFFIC, new Motion(5, Motion.Choice.NONE)));
        assertEquals(Float.NaN, new Motion(-1, Motion.Choice.NONE).kmh, 0);
    }

    /** At every speed something looks at what is near ahead. */
    @Test
    public void noSpeedIsWithoutAnAlertForNearThings() {
        int both = 0;
        for (float kmh = 0; kmh <= 130; kmh += 0.1f) {
            Motion m = new Motion(kmh, Motion.Choice.NONE);
            boolean near = FeatureGate.speed(FeatureId.CLOSE_OBJECTS, m) == Reason.NONE;
            boolean closing = FeatureGate.speed(FeatureId.CLOSING_IN, m) == Reason.NONE;
            assertEquals("at " + kmh, true, near || closing);
            if (near && closing) both++;
        }
        assertEquals("room for a speed that is a bit wrong", true, both >= 30);
        assertEquals(true, FeatureId.CLOSE_OBJECTS.uses(Place.FRONT) && FeatureId.CLOSING_IN.uses(Place.FRONT));
    }

    /** The same with what really is said about a thing in the own way, which the car reaches in less than a second. */
    @Test
    public void noSpeedIsSilentAboutWhatIsInTheWay() {
        for (Kind k : new Kind[]{Kind.PERSON, Kind.MOTORCYCLE, Kind.VEHICLE, Kind.CAR}) {
            for (float kmh = 10; kmh <= 30; kmh += 0.5f) {
                AlertLevel near = inTheWay(new CloseObjects(), k, kmh, 1.3f);
                AlertLevel closing = inTheWay(new ClosingIn(), k, kmh, 1.3f);
                assertEquals(k + " at " + kmh, true, near.compareTo(AlertLevel.WARNING) >= 0 || closing.compareTo(AlertLevel.WARNING) >= 0);
                if (kmh > Thresholds.CLOSE_MAX) continue;
                near = inTheWay(new CloseObjects(), k, kmh, 0.3f);
                assertEquals("slowly nearer, " + k + " at " + kmh, true, near.compareTo(AlertLevel.WARNING) >= 0);
            }
        }
    }

    private static AlertLevel inTheWay(Feature feature, Kind k, float kmh, float growth) {
        Look l = new Look(feature, Place.FRONT, kmh);
        if (FeatureGate.speed(feature.id(), l.sight.motion) != Reason.NONE) return AlertLevel.NONE;
        l.sight.source = SourceConfig.recorder(Place.FRONT);
        Track t = l.put(1, k, 0.4f, 0.35f, 0.6f, 0.85f);
        t.grows = t.inWay = true;
        for (int i = 0; i < 4; i++) {
            t.calm();
            t.growth = growth;
            t.gap = kmh / 3.6f / growth;
            t.reach = 1 / growth;
            t.brake = kmh / 3.6f * growth / 2;
            t.lastMs = l.now + 400;
            l.objects(400);
        }
        return l.level;
    }

    @Test
    public void tooCloseWorksSlowerWithPlacesInMetres() {
        SourceConfig straight = at("cam:0", Place.FRONT);
        straight.straight = true;
        straight.horizon = 40;
        straight.markRow = 90;
        SourceConfig recorder = SourceConfig.recorder(Place.FRONT);
        assertEquals("WORKING/WAITS_FOR_SPEED", tooClose(straight, 30));
        assertEquals("WORKING/NONE", tooClose(straight, 40));
        assertEquals("places in metres are off", "NEEDS_SETUP/PLACES_OFF", tooClose(recorder, 50));
        f.places = true;
        assertEquals("WORKING/NONE", tooClose(recorder, 20));
        assertEquals("WORKING/WAITS_FOR_SPEED", tooClose(recorder, 19));
        recorder.laid = true;
        assertEquals("a lens that nobody has measured", "NEEDS_SETUP/LINES_MISSING", tooClose(recorder, 50));
    }

    private String tooClose(SourceConfig s, float kmh) {
        f.sources = Collections.singletonList(s);
        f.live = Collections.singletonList(s.id);
        f.motion = new Motion(kmh, Motion.Choice.NONE);
        return FeatureGate.status(FeatureId.TOO_CLOSE, new TooClose(), true, false, f).toString();
    }

    @Test
    public void lowThingsNeedAModelThatKnowsThem() {
        f.noLowThings = true;
        assertEquals("NOT_POSSIBLE/NOT_BUILT", status(FeatureId.LOW_OBSTACLE));
        assertEquals("WORKING/NONE", status(FeatureId.CLOSE_OBJECTS));
    }
}
