/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.detect.LensShape;
import com.hadesvault.radar.core.detect.WideView;
import com.hadesvault.radar.core.layout.Layout;
import com.hadesvault.radar.core.layout.LayoutChoice;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import org.junit.Test;

import java.util.List;
import java.util.TreeMap;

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

    private static String ids(List<SourceConfig> sources) {
        StringBuilder b = new StringBuilder();
        for (SourceConfig c : sources) b.append(c.id.substring(4)).append(c.laid ? "*" : "").append(c.mirror ? "~" : "").append(' ');
        return b.toString().trim();
    }

    private static LayoutChoice says(LayoutChoice c, Place... places) {
        for (int i = 0; i < places.length; i++) if (places[i] != null) c.place(c.views.get(i), places[i]);
        return c;
    }

    @Test
    public void theUsualPictureIsSavedAsAlways() {
        RadarSettings s = new RadarSettings();
        AutoSetUp.useRecorder(s);
        assertEquals("front rear~ left right", ids(s.sources()));
        for (SourceConfig c : s.sources()) assertTrue(c.same(SourceConfig.recorder(c.place)) && c.checked && c.measured());
        SourceConfig right = s.source("rec:right");
        assertEquals("500 500 1000 1000",
                right.partLeft + " " + right.partTop + " " + right.partRight + " " + right.partBottom);
    }

    /** Views of a recorder take the rest out of the list, so the owner is told before he confirms them. */
    @Test
    public void saysWhetherViewsOfARecorderTakeSomethingOut() {
        RadarSettings s = new RadarSettings();
        assertFalse(AutoSetUp.takesOut(s));
        AutoSetUp.useRecorder(s);
        assertFalse("only other views of a recorder", AutoSetUp.takesOut(s));
        SourceConfig part = new SourceConfig("screen:1");
        part.checked = true;
        s.put(part);
        assertTrue(AutoSetUp.takesOut(s));
        AutoSetUp.useRecorder(s);
        assertFalse(AutoSetUp.takesOut(s));
        s.put(new SourceConfig("cam:0"));
        assertTrue(AutoSetUp.takesOut(s));
    }

    /** All that the owner has confirmed goes through the file of the settings. */
    @Test
    public void aStoredChoiceComesBackAsItWas() {
        LayoutChoice c = says(new LayoutChoice(Layout.grid(3, 2), null), Place.REAR, null, null, null, Place.FRONT, Place.LEFT);
        c.mirror(c.views.get(0), false);
        c.lens(c.views.get(0), LensShape.WIDE.with(60, 20));
        c.lens(c.views.get(5), LensShape.FISHEYE);
        RadarSettings s = new RadarSettings();
        AutoSetUp.useRecorder(s);
        AutoSetUp.useViews(s, c.confirmed("dvr/front/@_1", 1920, 1080));
        RadarSettings again = RadarSettings.from(new TreeMap<>(s.toMap()));
        assertEquals("rear* front* left*", ids(again.sources()));
        for (int i = 0; i < 3; i++) assertTrue(s.sources().get(i).same(again.sources().get(i)));
        SourceConfig rear = again.source("rec:rear");
        assertEquals("0 0 333 500", rear.partLeft + " " + rear.partTop + " " + rear.partRight + " " + rear.partBottom);
        assertTrue(rear.laid && rear.checked);
        assertFalse(rear.mirror || rear.measured());
        assertEquals("dvr/front/@_1", rear.series);
        assertEquals("wide,60,20", rear.lens);
        assertEquals(119, rear.shape);
    }

    /** Four quarters of another recorder look like those of the first player, but their lenses are those of nobody. */
    @Test
    public void theUsualPlacesInOtherVideosAreNotMeasured() {
        LayoutChoice c = says(new LayoutChoice(Layout.grid(2, 2), null), SourceConfig.RECORDER_PLACES);
        for (LayoutChoice.View v : c.views) c.lens(v, LensShape.FISHEYE);
        List<SourceConfig> all = c.confirmed("dvr/cam/@", 1920, 1080);
        assertEquals("front* rear*~ left* right*", ids(all));
        for (SourceConfig v : all) {
            assertEquals("dvr/cam/@", v.series);
            assertFalse(v.measured());
            assertNotNull("but surely very wide", WideView.of(v));
        }
        LayoutChoice one = says(new LayoutChoice(Layout.grid(1, 1), null), Place.REAR);
        assertNull("one large view is an ordinary camera", WideView.of(one.confirmed("dvr/cam/@", 1920, 1080).get(0)));
    }

    /** Another division of the picture says nothing about the start of Radar, which the owner may have switched off. */
    @Test
    public void otherViewsKeepTheirAreaAndTheStartWithTheCar() {
        RadarSettings s = new RadarSettings();
        AutoSetUp.useRecorder(s);
        assertTrue(s.recorderSetUp && s.startWithCar);
        SourceConfig front = s.source("rec:front").copy();
        front.zoneWidth = 60;
        s.put(front);
        s.startWithCar = false;
        AutoSetUp.useViews(s, says(new LayoutChoice(Layout.grid(1, 2), null), Place.FRONT, Place.REAR).confirmed("a/b/@", 1920, 1080));
        assertEquals("front* rear*~", ids(s.sources()));
        assertEquals(60, s.source("rec:front").zoneWidth);
        assertFalse(s.startWithCar);
        AutoSetUp.useRecorder(s);
        assertFalse(s.startWithCar);
        assertEquals(4, s.confirmed().size());
    }

    @Test
    public void theFirstViewsSwitchTheStartWithTheCarOn() {
        RadarSettings s = new RadarSettings();
        AutoSetUp.useViews(s, says(new LayoutChoice(Layout.grid(1, 1), null), Place.REAR).confirmed("a/b/@", 1920, 1080));
        assertTrue(s.startWithCar && s.recorderSetUp);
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
