/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.around.Traffic;
import com.hadesvault.radar.core.feature.FeatureId;
import com.hadesvault.radar.core.source.CameraInfo;
import com.hadesvault.radar.core.source.Geometry;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/** Settings and the fault file. */
public class SettingsTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void comesBackAsSaved() {
        RadarSettings s = new RadarSettings();
        SourceConfig left = new SourceConfig("cam:2");
        left.place = Place.LEFT;
        left.turn = 270;
        left.mirror = left.checked = left.straight = true;
        left.zoneTop = 35;
        left.horizon = 40;
        left.markRow = 70;
        SourceConfig part = new SourceConfig("screen:1");
        part.place = Place.TOP;
        part.partLeft = 100;
        part.partRight = 600;
        assertTrue(s.put(left) && s.put(part));
        s.muted = s.noticeRead = s.startWithCar = s.reverseChecked = s.floating = true;
        s.theme = RadarSettings.THEME_NIGHT;
        s.display = RadarSettings.DISPLAY_PICTURES;
        s.traffic = RadarSettings.TRAFFIC_RIGHT;
        s.metres = RadarSettings.METRES_NO;
        s.setOn(FeatureId.LENS, false);
        s.setOn(FeatureId.LOW_OBSTACLE, true);
        RadarSettings back = RadarSettings.from(s.toMap());
        assertEquals(s.toMap(), back.toMap());
        assertTrue(back.source("cam:2").same(left));
        assertTrue(back.source("screen:1").same(part));
        assertFalse(back.source("cam:2").same(part));
        assertEquals(new RadarSettings().toMap(), RadarSettings.from(new HashMap<>()).toMap());
        assertEquals("the car from above, also after an update", RadarSettings.DISPLAY_CAR,
                RadarSettings.from(new HashMap<>()).display);
        assertFalse("experimental", new RadarSettings().isOn(FeatureId.LOW_OBSTACLE));
        assertTrue(new RadarSettings().isOn(FeatureId.LENS));
        Map<String, Object> old = new HashMap<>();
        old.put("feature_LANE_LEAVING", true);
        assertFalse("nobody had chosen it", RadarSettings.from(old).isOn(FeatureId.LANE_LEAVING));
        s.setOn(FeatureId.LANE_LEAVING, true);
        assertTrue(RadarSettings.from(s.toMap()).isOn(FeatureId.LANE_LEAVING));
    }

    @Test
    public void repairsDamagedValues() {
        Map<String, Object> m = new HashMap<>();
        m.put("theme", "night");
        m.put("muted", 1);
        m.put("sensitivity", 99);
        m.put("display", 9);
        m.put("traffic", 3);
        m.put("metres", true);
        m.put("s0_id", "x".repeat(65));
        m.put("s1_id", "cam:" + "x".repeat(SourceConfig.MAX_ID));
        m.put("s2_id", "cam:");
        m.put("s3_id", 7);
        m.put("s4_id", "cam:3");
        m.put("s4_place", "ROOF");
        m.put("s4_checked", true);
        m.put("s4_turn", -100);
        m.put("s4_zone_width", -5);
        m.put("s4_zone_top", 5000);
        m.put("s4_left", 5000);
        m.put("s4_right", 2);
        m.put("s4_horizon", 60);
        m.put("s4_mark", 50);
        m.put("s5_id", "cam:3");
        m.put("s99_id", "cam:9");
        RadarSettings s = RadarSettings.from(m);
        assertEquals(1, s.sources().size());
        SourceConfig c = s.source("cam:3");
        assertFalse("an unknown place must be confirmed again", c.checked);
        assertEquals(180, c.turn);
        assertEquals(20, c.zoneWidth);
        assertEquals(80, c.zoneTop);
        assertEquals(950, c.partLeft);
        assertEquals(1000, c.partRight);
        assertEquals(SourceConfig.NO_LINE, c.markRow);
        assertEquals(RadarSettings.THEME_AUTO, s.theme);
        assertEquals(RadarSettings.METRES_ASK, s.metres);
        assertEquals(2, s.sensitivity);
        assertFalse(s.muted);
    }

    @Test
    public void aNewCameraNeedsANewTestOfTheReversingCamera() {
        RadarSettings s = new RadarSettings();
        s.put(new SourceConfig("cam:1"));
        s.reverseChecked = true;
        s.put(new SourceConfig("cam:1"));
        s.put(new SourceConfig("screen:1"));
        s.removeSource("cam:1");
        assertTrue(s.reverseChecked);
        assertTrue(RadarSettings.from(s.toMap()).reverseChecked);
        s.put(new SourceConfig("cam:2"));
        assertFalse(s.reverseChecked);
        assertFalse(RadarSettings.from(new HashMap<>()).reverseChecked);
    }

    @Test
    public void unfinishedSourcesAreNotOpened() {
        RadarSettings s = new RadarSettings();
        SourceConfig done = new SourceConfig("cam:1");
        done.checked = true;
        SourceConfig whole = new SourceConfig("screen:1");
        whole.checked = true; // The whole screen, and no fixed place that shows what it is.
        assertTrue(s.put(new SourceConfig("cam:0")) && s.put(done) && s.put(whole));
        assertEquals(3, s.sources().size());
        assertEquals(1, s.confirmed().size());
        assertEquals("cam:1", RadarSettings.from(s.toMap()).confirmed().get(0).id);
    }

    @Test
    public void holdsUpToEightSources() {
        RadarSettings s = new RadarSettings();
        for (int i = 0; i < 8; i++) assertTrue(s.put(new SourceConfig("cam:" + i)));
        assertFalse(s.put(new SourceConfig("cam:8")));
        SourceConfig c = s.source("cam:3");
        c.turn = 90;
        assertEquals("only a copy", 0, s.source("cam:3").turn);
        assertTrue(s.put(c));
        assertEquals(90, s.source("cam:3").turn);
        assertEquals("cam:3", s.sources().get(3).id);
        s.removeSource("cam:3");
        assertNull(s.source("cam:3"));
        assertEquals(7, RadarSettings.from(s.toMap()).sources().size());
    }

    @Test
    public void aNewCameraIsNotAMirror() {
        for (CameraInfo.Side side : CameraInfo.Side.values()) {
            SourceConfig c = SourceConfig.of(new CameraInfo("1", side, 0, false, new int[0], new int[0]));
            assertEquals("cam:1", c.id);
            assertEquals("1", c.cameraId());
            assertFalse(Geometry.mirrored(side == CameraInfo.Side.FRONT, c.mirror));
        }
    }

    @Test
    public void faultFileHoldsNoMessages() {
        FaultFile f = new FaultFile(new File(folder.getRoot(), "f.txt"));
        assertEquals("", f.text());
        f.add("crash", new IllegalStateException("secret", new RuntimeException("hidden")), true);
        f.add("camera_error_4", null, false);
        String text = f.text();
        assertTrue(text.contains("java.lang.IllegalStateException"));
        assertTrue(text.contains("because of java.lang.RuntimeException"));
        assertTrue(text.contains("# camera_error_4"));
        assertFalse(text.contains("secret") || text.contains("hidden"));
    }

    @Test
    public void faultFileStaysSmallAndKeepsCrashes() {
        FaultFile f = new FaultFile(new File(folder.getRoot(), "f.txt"));
        for (int i = 0; i < 100; i++) f.add("handled " + i, new RuntimeException(), false);
        assertFalse(f.text().contains("handled 99"));
        f.add("crash", new RuntimeException(), true);
        assertTrue(f.text().contains("# crash"));
        assertTrue(f.text().length() <= FaultFile.MAX_CHARS);
        String cut = FaultFile.shorten("# old\n" + "x".repeat(FaultFile.MAX_CHARS) + "\n# new\nend");
        assertEquals("# new\nend", cut);
    }

    /** Android 9 knows no night, and a white page in a dark car blinds. */
    @Test
    public void thePagesAreDarkWhereAndroidHasNoNight() {
        int auto = RadarSettings.THEME_AUTO, day = RadarSettings.THEME_DAY, night = RadarSettings.THEME_NIGHT;
        assertEquals(night, RadarSettings.colours(auto, true, 28));
        assertEquals(auto, RadarSettings.colours(auto, true, 29));
        assertEquals("in a launcher", night, RadarSettings.colours(auto, false, 34));
        for (boolean own : new boolean[] {true, false}) assertEquals("the owner's choice", day, RadarSettings.colours(day, own, 28));
        assertEquals(day, RadarSettings.nextTheme(auto, 28));
        assertEquals(night, RadarSettings.nextTheme(day, 28));
        assertEquals(day, RadarSettings.nextTheme(night, 28));
        assertEquals(day, RadarSettings.nextTheme(auto, 34));
        assertEquals(night, RadarSettings.nextTheme(day, 34));
        assertEquals(auto, RadarSettings.nextTheme(night, 34));
    }

    /** Nothing tells Radar in which car it is. Only the owner does, or an edition that is made for one car. */
    @Test
    public void metresNeedTheWordOfTheOwner() {
        RadarSettings s = new RadarSettings();
        assertFalse(s.mayHaveMetres());
        AutoSetUp.apply(s, true);
        assertEquals("the app of the maker is no proof", RadarSettings.METRES_ASK, s.metres);
        assertTrue(s.mayHaveMetres());
        s.removeSource(SourceConfig.recorder(Place.LEFT).id);
        assertFalse(s.mayHaveMetres());
        assertTrue(s.inMeasuredCar());
        assertEquals(RadarSettings.METRES_YES, s.metres);
        assertFalse("said once is enough", s.inMeasuredCar());
        s.metres = RadarSettings.METRES_NO;
        assertFalse(s.inMeasuredCar());
        assertEquals("never against the owner", RadarSettings.METRES_NO, s.metres);
    }

    /** The choice of the owner counts, else what the app around Radar has found out, else nobody knows. */
    @Test
    public void theSideOfTheRoadIsNeverGuessed() {
        RadarSettings s = new RadarSettings();
        assertEquals(Traffic.UNKNOWN, s.traffic(Traffic.UNKNOWN));
        assertEquals(Traffic.LEFT_HAND, s.traffic(Traffic.LEFT_HAND));
        s.traffic = RadarSettings.TRAFFIC_RIGHT;
        assertEquals(Traffic.RIGHT_HAND, s.traffic(Traffic.LEFT_HAND));
        s.traffic = RadarSettings.TRAFFIC_LEFT;
        assertEquals(Traffic.LEFT_HAND, s.traffic(Traffic.UNKNOWN));
    }
}
