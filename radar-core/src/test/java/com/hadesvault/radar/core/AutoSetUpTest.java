/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import org.junit.Test;

public class AutoSetUpTest {
    private static SourceConfig camera(String id) {
        SourceConfig c = new SourceConfig(SourceConfig.CAMERA + id);
        c.checked = true;
        return c;
    }

    @Test
    public void aFirstStartNeedsNoQuestion() {
        RadarSettings s = new RadarSettings();
        assertEquals(AutoSetUp.Done.NEW, AutoSetUp.apply(s, true));
        assertEquals(4, s.confirmed().size());
        assertTrue(s.startWithCar);
        assertFalse(s.needsReverseTest());
        SourceConfig rear = s.source("rec:rear");
        assertEquals(Place.REAR, rear.place);
        assertTrue(rear.mirror);
        assertFalse(s.source("rec:left").mirror);
        assertEquals(AutoSetUp.Done.NOTHING, AutoSetUp.apply(RadarSettings.from(s.toMap()), true));
    }

    @Test
    public void chosenCamerasAreReplacedWhereTheMakerNeedsThem() {
        RadarSettings s = new RadarSettings();
        for (String id : new String[]{"8", "9", "10", "11"}) assertTrue(s.put(camera(id)));
        s.reverseChecked = s.noticeRead = true;
        assertEquals("another player keeps its cameras", AutoSetUp.Done.NOTHING, AutoSetUp.apply(s, false));
        assertEquals(AutoSetUp.Done.REPLACED, AutoSetUp.apply(s, true));
        for (SourceConfig c : s.sources()) assertTrue(c.isRecorder());
        assertFalse("the notice is another one now", s.noticeRead);
        assertTrue(s.startWithCar);
        assertEquals(4, s.sources().size());
    }

    /** The welcome page of a launcher has the notice about the recorder; in whatever order the two come, it counts. */
    @Test
    public void aNoticeAboutTheRecorderIsNotAskedForAgain() {
        RadarSettings first = new RadarSettings();
        first.readNotice(true);
        assertEquals(AutoSetUp.Done.NEW, AutoSetUp.apply(first, true));
        assertTrue(first.noticeRead);
        RadarSettings after = new RadarSettings();
        AutoSetUp.apply(after, true);
        after.readNotice(true);
        RadarSettings again = RadarSettings.from(after.toMap());
        assertEquals(AutoSetUp.Done.NOTHING, AutoSetUp.apply(again, true));
        assertTrue(again.noticeRead && again.recorderNoticeRead && again.startWithCar);
        RadarSettings cameras = new RadarSettings();
        cameras.readNotice(false);
        AutoSetUp.apply(cameras, true);
        assertFalse("that one was about cameras", cameras.noticeRead);
    }

    @Test
    public void laterChoicesOfTheOwnerStay() {
        RadarSettings s = new RadarSettings();
        AutoSetUp.apply(s, true);
        s.noticeRead = true;
        s.startWithCar = false;
        s.removeSource("rec:left");
        s.put(new SourceConfig("screen:1"));
        assertEquals(AutoSetUp.Done.NOTHING, AutoSetUp.apply(s, true));
        assertFalse(s.startWithCar);
        assertNull(s.source("rec:left"));
        s.put(camera("8"));
        assertEquals("but never a camera", AutoSetUp.Done.REPLACED, AutoSetUp.apply(s, true));
        assertNull(s.source("cam:8"));
        assertTrue("once is enough", s.noticeRead);
        assertEquals(4, s.sources().size());
    }

    @Test
    public void theKindsOfSources() {
        SourceConfig r = SourceConfig.recorder(Place.LEFT);
        assertTrue(r.isRecorder());
        assertFalse(r.isCamera() || r.isScreen());
        r.place = Place.TOP;
        r.turn = 90;
        r.mirror = true;
        r.clean();
        assertEquals(Place.LEFT, r.place);
        assertEquals(0, r.turn);
        assertFalse(r.mirror);
        java.util.Map<String, Object> m = new java.util.HashMap<>();
        new SourceConfig("rec:nowhere").write(m, "a_");
        assertNull(SourceConfig.read(m, "a_"));
        RadarSettings s = new RadarSettings();
        s.put(camera("0"));
        assertTrue(s.needsReverseTest());
        s.reverseChecked = true;
        assertFalse(s.needsReverseTest());
    }
}
