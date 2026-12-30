/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.hadesvault.radar.core.AutoSetUp;
import com.hadesvault.radar.core.RadarSettings;

import org.junit.Test;

/** One to four views in one picture, and what is saved of them. */
public class PictureLayoutTest {
    private static final PictureLayout FOUR = PictureLayout.of(PictureLayout.Form.FOUR);

    private static String ids(List<SourceConfig> sources) {
        List<String> out = new ArrayList<>();
        for (SourceConfig c : sources) out.add(c.id.substring(4) + (c.cut ? "*" : "") + (c.mirror ? "~" : ""));
        return out.toString();
    }

    @Test
    public void theUsualPictureIsSavedAsAlways() {
        List<SourceConfig> s = FOUR.sources();
        assertEquals("[front, rear~, left, right]", ids(s));
        for (SourceConfig c : s) {
            assertTrue(c.same(SourceConfig.recorder(c.place)));
            assertTrue(c.checked && c.wideLens());
        }
        SourceConfig right = s.get(3);
        assertEquals("500 500 1000 1000",
                right.partLeft + " " + right.partTop + " " + right.partRight + " " + right.partBottom);
    }

    @Test
    public void oldSettingsWithoutThePartsKeepTheUsualOnes() {
        Map<String, Object> m = new TreeMap<>();
        SourceConfig.recorder(Place.REAR).write(m, "a_");
        for (String k : new String[]{"cut", "left", "top", "right", "bottom", "mirror"}) m.remove("a_" + k);
        // Older versions saved the whole picture here, without any meaning.
        m.put("a_left", 0);
        m.put("a_right", 1000);
        SourceConfig c = SourceConfig.read(m, "a_");
        assertTrue(c.same(SourceConfig.recorder(Place.REAR)));
        assertEquals(500, c.partLeft);
        assertTrue(c.mirror);
    }

    @Test
    public void eachFormIsFoundAgainInTheSettings() {
        for (PictureLayout.Form f : PictureLayout.Form.values()) {
            PictureLayout l = PictureLayout.of(f);
            assertEquals(f, l.form());
            assertEquals(f, PictureLayout.of(l.sources()).form());
            assertEquals(ids(l.sources()), ids(PictureLayout.of(l.sources()).sources()));
        }
        assertNull(PictureLayout.of(new ArrayList<>()));
    }

    @Test
    public void threeCamerasInFourParts() {
        PictureLayout three = FOUR.withPlace(2, null);
        assertEquals("[front, rear~, right]", ids(three.sources()));
        PictureLayout again = PictureLayout.of(three.sources());
        assertEquals(PictureLayout.Form.FOUR, again.form());
        assertNull(again.parts.get(2).place);
    }

    @Test
    public void aSideIsNeverThereTwice() {
        PictureLayout l = FOUR.withPlace(0, Place.LEFT);
        assertEquals("[left*, rear~, front*, right]", ids(l.sources()));
        l = PictureLayout.of(PictureLayout.Form.SIDE_BY_SIDE).withPlace(0, Place.REAR);
        assertEquals("[rear*~, front*]", ids(l.sources()));
        assertThrows(IllegalArgumentException.class, () -> new PictureLayout(Arrays.asList(
                new PictureLayout.Part(0, 0, 500, 1000, Place.REAR, false),
                new PictureLayout.Part(500, 0, 1000, 1000, Place.REAR, false))));
        assertThrows(IllegalArgumentException.class, () -> new PictureLayout(new ArrayList<>()));
        assertThrows(IllegalArgumentException.class, () -> new PictureLayout(Arrays.asList(
                new PictureLayout.Part(0, 0, 1001, 1000, Place.REAR, false))));
    }

    @Test
    public void aMirrorThatWasSetStays() {
        PictureLayout l = PictureLayout.of(PictureLayout.Form.ONE).withPlace(0, Place.REAR);
        assertTrue(l.sources().get(0).mirror);
        l = l.withMirror(0, false);
        SourceConfig c = l.sources().get(0);
        assertFalse(c.mirror);
        Map<String, Object> m = new TreeMap<>();
        c.write(m, "a_");
        assertTrue(SourceConfig.read(m, "a_").same(c));
        assertFalse("one large view is an ordinary camera", c.wideLens());
    }

    @Test
    public void confirmedViewsReplaceTheOthersAndKeepTheirArea() {
        RadarSettings s = new RadarSettings();
        AutoSetUp.useRecorder(s);
        SourceConfig front = s.source("rec:front").copy();
        front.zoneWidth = 60;
        s.put(front);
        AutoSetUp.useLayout(s, PictureLayout.of(PictureLayout.Form.STACKED));
        assertEquals("[front*, rear*~]", ids(s.sources()));
        assertEquals(front.zoneWidth, s.source("rec:front").zoneWidth);
        assertTrue(s.recorderSetUp && s.startWithCar);
    }

    /** Another division of the picture says nothing about the start of Radar, which the owner may have switched off. */
    @Test
    public void onlyTheFirstLayoutSwitchesTheStartWithTheCarOn() {
        RadarSettings s = new RadarSettings();
        AutoSetUp.useLayout(s, PictureLayout.of(PictureLayout.Form.STACKED));
        assertTrue(s.startWithCar);
        s.startWithCar = false;
        AutoSetUp.useLayout(s, PictureLayout.of(PictureLayout.Form.FOUR));
        assertFalse(s.startWithCar);
        assertEquals(4, s.confirmed().size());
    }
}
