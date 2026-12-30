/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.client.RadarContract;
import com.hadesvault.radar.Symbols;
import com.hadesvault.radar.core.Banner;
import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.feature.Motion;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class ShownTest {
    @Test
    public void theWorstLivePictureDecidesAboutTheDetection() {
        assertEquals(Shown.DETECTION_UNKNOWN, Shown.detection(Collections.emptyList()));
        assertEquals(RadarContract.DETECTION_RUNNING, Shown.detection(Arrays.asList(Banner.WATCHING, Banner.DANGER)));
        assertEquals(RadarContract.DETECTION_STARTING, Shown.detection(Arrays.asList(Banner.WATCHING, Banner.STARTING)));
        assertEquals(RadarContract.DETECTION_NOT_AVAILABLE, Shown.detection(Arrays.asList(Banner.NOT_AVAILABLE)));
        assertEquals(RadarContract.DETECTION_STOPPED, Shown.detection(Arrays.asList(Banner.DETECTION_OFF)));
        assertEquals(RadarContract.DETECTION_STOPPED, Shown.detection(Arrays.asList(Banner.WATCHING, Banner.TOO_SLOW)));
        assertEquals(RadarContract.DETECTION_STOPPED, Shown.detection(Arrays.asList(Banner.WATCHING, Banner.SELDOM)));
        assertEquals(RadarContract.DETECTION_STOPPED, Shown.detection(Arrays.asList(Banner.WARNING, Banner.STOPPED)));
    }

    /** One thing, one symbol. */
    @Test
    public void theAlertHasASymbolOnlyWhenItsThingHasNoMark() {
        Scene s = new Scene();
        int person = Kind.PERSON.ordinal();
        assertFalse("behind the car, and its picture is not shown", Shown.marked(s, person, AlertLevel.DANGER));
        s.count = 2;
        s.kinds[0] = Kind.CAR;
        s.levels[0] = AlertLevel.NONE;
        s.kinds[1] = Kind.PERSON;
        s.levels[1] = AlertLevel.DANGER;
        assertTrue(Shown.marked(s, person, AlertLevel.DANGER));
        assertFalse("something moved", Shown.marked(s, Symbols.MOVED, AlertLevel.DANGER));
        s.levels[1] = AlertLevel.NONE;
        assertFalse("this person is not the one", Shown.marked(s, person, AlertLevel.DANGER));
        assertFalse("another picture", Shown.marked(s, person, AlertLevel.NONE));
    }

    @Test
    public void theWindowGoesAwayForTheReversingView() {
        assertTrue(WindowSpot.reversing(true, Motion.Choice.NONE));
        assertTrue("also when Android tells nothing", WindowSpot.reversing(false, Motion.Choice.REVERSING));
        assertFalse(WindowSpot.reversing(false, Motion.Choice.PARKING));
        assertFalse(WindowSpot.reversing(false, Motion.Choice.NONE));
    }
}
