/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.Alert;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.feature.FeatureId;

import org.junit.Test;

public class AlertLogTest {
    private final AlertLog log = new AlertLog();

    private static Alert alert(AlertLevel level, String source) {
        return new Alert(level, FeatureId.CLOSE_OBJECTS, source, Kind.PERSON);
    }

    @Test
    public void noAlertIsNoEntry() {
        assertFalse(log.add(Alert.NONE, "", 1, 1));
        assertTrue(log.entries().isEmpty());
    }

    @Test
    public void aLastingAlertIsOneEntryWithItsHighestLevel() {
        assertTrue(log.add(alert(AlertLevel.WARNING, "cam:0"), "careful", 100, 0));
        assertFalse(log.add(alert(AlertLevel.WARNING, "cam:0"), "careful", 200, 4000));
        assertTrue(log.add(alert(AlertLevel.DANGER, "cam:0"), "danger", 300, 8000));
        assertFalse(log.add(alert(AlertLevel.NOTICE, "cam:0"), "seen", 400, 9000));
        assertEquals(1, log.entries().size());
        AlertLog.Entry e = log.entries().iterator().next();
        assertEquals(100, e.at);
        assertEquals(AlertLevel.DANGER, e.level);
        assertEquals("danger", e.text);
    }

    @Test
    public void aPauseOrAnotherCameraMakesANewEntryAndTheNewestIsFirst() {
        log.add(alert(AlertLevel.WARNING, "cam:0"), "a", 1, 0);
        log.add(alert(AlertLevel.WARNING, "cam:1"), "b", 2, 10);
        log.add(alert(AlertLevel.WARNING, "cam:0"), "c", 3, AlertLog.GAP_MS + 1);
        assertEquals(3, log.entries().size());
        assertEquals("c", log.entries().iterator().next().text);
    }

    @Test
    public void twoAlertsInTurnsDoNotFillTheList() {
        for (int i = 0; i < 50; i++) log.add(alert(AlertLevel.WARNING, "cam:" + i % 2), "x", i, i * 1000L);
        assertEquals(2, log.entries().size());
    }

    @Test
    public void keepsOnlyTheLastOnes() {
        for (int i = 0; i < 50; i++) log.add(alert(AlertLevel.WARNING, "cam:" + i), "x" + i, i, i);
        assertEquals(AlertLog.MAX, log.entries().size());
        assertEquals("x49", log.entries().iterator().next().text);
    }
}
