/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.Zone;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.PostProcessTest;
import com.hadesvault.radar.core.detect.Track;
import com.hadesvault.radar.core.detect.Tracker;
import com.hadesvault.radar.core.source.SourceConfig;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AlertTest {
    private static final SourceConfig SOURCE = new SourceConfig("cam:0");
    private final Zone zone = SOURCE.zone();
    private final Tracker tracker = new Tracker();
    private final Arbiter engine = new Arbiter();
    private final Feature feature = new CloseObjects();

    private Track put(int id, Kind kind, float x, float height, float growth) {
        Track t = tracker.tracks[tracker.count++];
        t.begin(id, kind, PostProcessTest.d(0, 0.9f, x - height / 4, 0.95f - height, x + height / 4, 0.95f), 0);
        t.confirmed = true;
        t.growth = growth;
        return t;
    }

    private void update(long now) {
        Sight s = new Sight();
        s.source = SOURCE;
        s.objects = tracker;
        s.now = now;
        engine.begin(FeatureId.CLOSE_OBJECTS, SOURCE.id, now, 1000);
        feature.look(s, engine);
        engine.update(now);
    }

    private AlertLevel tone(long now) {
        update(now);
        return engine.tone;
    }

    @Test
    public void zoneIsNarrowerAtTheTop() {
        Zone z = new Zone(0.5f, 0.6f, 0.4f);
        assertEquals(0.2f, z.leftAt(1), 1e-4);
        assertEquals(0.8f, z.rightAt(1), 1e-4);
        assertEquals(0.35f, z.leftAt(0.4f), 1e-4);
        assertTrue(z.holds(0.45f, 0.55f, 0.9f));
        assertFalse("above", z.holds(0.45f, 0.55f, 0.3f));
        assertFalse("beside", z.holds(0f, 0.15f, 0.95f));
        assertFalse("only touches", z.holds(0f, 0.25f, 1f));
        assertTrue("covers all", z.holds(0f, 1f, 1f));
        new Zone(0.5f, 0.6f, 1f).holds(0, 1, 1);
    }

    @Test
    public void levels() {
        assertEquals(AlertLevel.NOTICE, AlertRules.level(put(1, Kind.PERSON, 0.5f, 0.15f, 0), zone));
        assertEquals(AlertLevel.WARNING, AlertRules.level(put(2, Kind.PERSON, 0.5f, 0.35f, 0), zone));
        assertEquals(AlertLevel.DANGER, AlertRules.level(put(3, Kind.PERSON, 0.5f, 0.7f, 0), zone));
        assertEquals(AlertLevel.WARNING, AlertRules.level(put(4, Kind.CAR, 0.5f, 0.7f, 0), zone));
        assertEquals(AlertLevel.DANGER, AlertRules.level(put(5, Kind.CAR, 0.5f, 0.7f, 0.4f), zone));
        assertEquals(AlertLevel.WARNING, AlertRules.level(put(6, Kind.CAR, 0.5f, 0.15f, 0.4f), zone));
        assertEquals("beside", AlertLevel.NONE, AlertRules.level(put(7, Kind.CAR, 0.02f, 0.35f, 0), zone));
        assertEquals("coming in", AlertLevel.NOTICE, AlertRules.level(put(8, Kind.CAR, 0.02f, 0.35f, 0.8f), zone));
        assertEquals("small animal", AlertLevel.WARNING, AlertRules.level(put(9, Kind.CAT, 0.5f, 0.15f, 0), zone));
        Track unsure = put(10, Kind.PERSON, 0.5f, 0.9f, 1);
        unsure.confirmed = false;
        assertEquals(AlertLevel.NONE, AlertRules.level(unsure, zone));
    }

    @Test
    public void holdsALevelForAShortTime() {
        put(1, Kind.PERSON, 0.5f, 0.35f, 0);
        update(0);
        assertEquals(AlertLevel.WARNING, engine.alert.level);
        assertEquals(Kind.PERSON, engine.alert.kind);
        tracker.clear();
        update(500);
        assertEquals(AlertLevel.WARNING, engine.alert.level);
        update(800);
        assertEquals(AlertLevel.NONE, engine.alert.level);
        assertNull(engine.alert.kind);
    }

    @Test
    public void lastingWarningSoundsOnce() {
        put(1, Kind.CAR, 0.5f, 0.6f, 0);
        assertEquals(AlertLevel.WARNING, tone(0));
        for (long t = 100; t < 60_000; t += 100) assertEquals(AlertLevel.NONE, tone(t));
    }

    @Test
    public void lastingDangerSoundsThreeTimes() {
        put(1, Kind.PERSON, 0.5f, 0.7f, 0);
        int tones = 0;
        long last = -10_000;
        for (long t = 0; t < 60_000; t += 100) {
            if (tone(t) == AlertLevel.NONE) continue;
            assertTrue(t - last >= Thresholds.DANGER_GAP_MS);
            last = t;
            tones++;
        }
        assertEquals(3, tones);
    }

    private AlertLevel quiet(AlertLevel level, AlertLevel person, long now) {
        engine.begin(FeatureId.TOO_CLOSE, SOURCE.id, now, 1000);
        if (level != AlertLevel.NONE) engine.quiet(level, null, 1);
        engine.begin(FeatureId.CLOSE_OBJECTS, SOURCE.id, now, 1000);
        if (person != AlertLevel.NONE) engine.add(person, Kind.PERSON, 7);
        engine.update(now);
        return engine.tone;
    }

    @Test
    public void aQuietWarningIsSilentAndAQuietDangerSoundsOnce() {
        int tones = 0;
        for (long t = 5000; t < 60_000; t += 100) {
            // Between careful and danger all the time, as in close traffic.
            AlertLevel level = t / 4000 % 2 == 0 ? AlertLevel.WARNING : AlertLevel.DANGER;
            AlertLevel tone = quiet(level, AlertLevel.NONE, t);
            assertEquals(level == AlertLevel.DANGER ? level : engine.alert.level, engine.alert.level);
            if (tone != AlertLevel.NONE) tones++;
        }
        assertEquals(1, tones);
        for (long t = 60_000; t < 65_000; t += 100) assertEquals(AlertLevel.NONE, quiet(AlertLevel.NONE, AlertLevel.NONE, t));
        assertEquals("after it was over", AlertLevel.DANGER, quiet(AlertLevel.DANGER, AlertLevel.NONE, 65_000));
    }

    @Test
    public void aNewRedOneAfterALongAmberOneSoundsAgain() {
        StringBuilder tones = new StringBuilder();
        for (long t = 5000; t < 160_000; t += 100) {
            boolean red = t < 8000 || t >= 30_000 && t < 33_000 || t >= 90_000;
            if (quiet(red ? AlertLevel.DANGER : AlertLevel.WARNING, AlertLevel.NONE, t) != AlertLevel.NONE) tones.append(t).append(' ');
        }
        assertEquals("not after a short time, and not while it stays red", "5000 90000 ", tones.toString());
    }

    /** The tones of the others come at the same moments, whatever a quiet one does meanwhile. */
    @Test
    public void aQuietAlertTakesNoToneAway() {
        for (AlertLevel quiet : new AlertLevel[]{AlertLevel.WARNING, AlertLevel.DANGER}) {
            for (AlertLevel person : new AlertLevel[]{AlertLevel.WARNING, AlertLevel.DANGER}) {
                assertEquals(quiet + " " + person, tones(AlertLevel.NONE, person), tones(quiet, person));
            }
        }
    }

    private static String tones(AlertLevel quiet, AlertLevel person) {
        AlertTest t = new AlertTest();
        StringBuilder out = new StringBuilder();
        for (long now = 5000; now < 40_000; now += 100) {
            boolean there = now >= 8000 && now % 15_000 < 6000;
            AlertLevel tone = t.quiet(quiet, there ? person : AlertLevel.NONE, now);
            if (there && tone != AlertLevel.NONE) out.append(now).append(tone).append(' ');
            if (there && quiet == AlertLevel.WARNING) assertEquals("the loud one is shown", Kind.PERSON, t.engine.alert.kind);
        }
        return out.toString();
    }

    @Test
    public void higherLevelSoundsAtOnce() {
        Track t = put(1, Kind.PERSON, 0.5f, 0.35f, 0);
        assertEquals(AlertLevel.WARNING, tone(0));
        t.growth = 0.7f;
        assertEquals("not two tones in one", AlertLevel.NONE, tone(300));
        assertEquals(AlertLevel.DANGER, tone(700));
    }

    @Test
    public void newObjectWaitsForTheCoolDown() {
        put(1, Kind.CAR, 0.5f, 0.6f, 0);
        tone(0);
        tracker.clear();
        put(2, Kind.CAR, 0.5f, 0.6f, 0);
        assertEquals(AlertLevel.NONE, tone(2000));
        assertEquals(AlertLevel.WARNING, tone(Thresholds.WARNING_GAP_MS));
    }

    @Test
    public void noticeIsSilent() {
        put(1, Kind.CAR, 0.5f, 0.15f, 0);
        assertEquals(AlertLevel.NONE, tone(0));
        assertEquals(AlertLevel.NOTICE, engine.alert.level);
    }

    @Test
    public void mostUrgentOfSeveralSourcesWins() {
        hint(FeatureId.CLOSE_OBJECTS, "cam:0", AlertLevel.WARNING, 1, 0);
        hint(FeatureId.CROSS_TRAFFIC, "cam:1", AlertLevel.DANGER, 2, 0);
        engine.update(0);
        assertEquals("cam:1", engine.alert.sourceId);
        assertEquals(FeatureId.CROSS_TRAFFIC, engine.alert.feature);
        assertEquals(AlertLevel.DANGER, engine.tone);
        engine.drop("cam:1");
        engine.update(100);
        assertEquals("held for a moment", AlertLevel.DANGER, engine.alert.level);
        engine.update(800);
        assertEquals("cam:0", engine.alert.sourceId);
        assertEquals(AlertLevel.WARNING, engine.alert.level);
    }

    @Test
    public void equalLevelsDoNotJump() {
        hint(FeatureId.MOVED_NEAR, "cam:1", AlertLevel.WARNING, 1, 0);
        engine.update(0);
        hint(FeatureId.MOVED_NEAR, "cam:0", AlertLevel.WARNING, 1, 100);
        hint(FeatureId.MOVED_NEAR, "cam:2", AlertLevel.WARNING, 1, 100);
        hint(FeatureId.CLOSE_OBJECTS, "cam:2", AlertLevel.WARNING, 1, 100);
        engine.update(100);
        assertEquals("cam:1", engine.alert.sourceId);
    }

    @Test
    public void cameraNoticeNeverHidesTheRoad() {
        for (FeatureId camera : new FeatureId[] {FeatureId.LENS, FeatureId.PICTURE_LOST}) {
            for (AlertLevel level : new AlertLevel[] {AlertLevel.NOTICE, AlertLevel.WARNING}) {
                Arbiter a = new Arbiter();
                a.begin(camera, "cam:1", 0, 9000);
                a.add(level, null, 1);
                a.update(0);
                assertEquals(camera, a.alert.feature);
                a.begin(FeatureId.BLIND_SPOT, "cam:2", 100, 1000);
                a.add(level, null, 2);
                a.update(100);
                assertEquals(FeatureId.BLIND_SPOT, a.alert.feature);
                a.update(200);
                assertEquals("and stays", FeatureId.BLIND_SPOT, a.alert.feature);
                a.update(2000);
                assertEquals("still there afterwards", camera, a.alert.feature);
            }
        }
    }

    @Test
    public void flickeringLevelSoundsOnce() {
        Track t = put(1, Kind.CAR, 0.5f, 0.31f, 0);
        assertEquals(AlertLevel.WARNING, tone(0));
        for (long at = 1000; at < 60_000; at += 1000) {
            t.top = at % 2000 == 0 ? 0.64f : 0.7f;
            assertEquals(AlertLevel.NONE, tone(at));
        }
        t.top = 0.7f;
        for (long at = 60_000; at < 64_000; at += 1000) tone(at);
        t.top = 0.64f;
        assertEquals("after a calm time", AlertLevel.WARNING, tone(64_000));
    }

    @Test
    public void oldHintsEnd() {
        hint(FeatureId.CLOSE_OBJECTS, "cam:0", AlertLevel.DANGER, 1, 0);
        engine.update(0);
        engine.update(1000);
        assertEquals(AlertLevel.DANGER, engine.alert.level);
        engine.update(1800);
        assertEquals(AlertLevel.NONE, engine.alert.level);
        assertNull(engine.alert.feature);
    }

    private void hint(FeatureId f, String source, AlertLevel level, int id, long now) {
        engine.begin(f, source, now, 1000);
        engine.add(level, Kind.CAR, id);
    }
}
