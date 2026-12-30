/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import static com.hadesvault.radar.core.detect.PostProcessTest.CAR;
import static com.hadesvault.radar.core.detect.PostProcessTest.LABELS;
import static com.hadesvault.radar.core.detect.PostProcessTest.PERSON;
import static com.hadesvault.radar.core.detect.PostProcessTest.d;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.PostProcess;
import com.hadesvault.radar.core.detect.Tracker;
import com.hadesvault.radar.core.feature.AlertLevel;

import org.junit.Test;

public class SceneTest {
    /** The box still moves with the picture, but nobody knows whether the thing is there. */
    @Test
    public void whatWasNotSeenForLongIsShownNowhere() {
        Tracker t = new Tracker();
        Detection[] raw = {d(CAR, 0.9f, 0.1f, 0.1f, 0.3f, 0.3f)};
        PostProcess p = new PostProcess();
        for (int i = 0; i < 3; i++) {
            p.run(raw, 1, LABELS, 0.5f);
            t.update(p, i * 100, Tracker.KEEP_MS, 0.5f);
        }
        Scene s = new Scene();
        s.fill(t, 200 + Scene.UNSEEN_MS);
        assertEquals(1, s.count);
        long changes = s.changes();
        s.fill(t, 200 + Scene.UNSEEN_MS);
        assertEquals("the same boxes", changes, s.changes());
        t.tracks[0].left += 0.01f;
        s.fill(t, 200 + Scene.UNSEEN_MS);
        assertEquals(changes + 1, s.changes());
        assertTrue(s.strength(0) < 0.4f);
        s.fill(t, 200 + Scene.PALE_MS);
        assertEquals(1, s.strength(0), 0);
        s.fill(t, 201 + Scene.UNSEEN_MS);
        assertEquals(0, s.count);
        assertEquals(changes + 2, s.changes());
        t.tracks[0].lost = true;
        s.fill(t, 200 + Scene.LOST_MS);
        assertEquals(1, s.count);
        s.fill(t, 201 + Scene.LOST_MS);
        assertEquals("nobody knows where it is", 0, s.count);
    }

    @Test
    public void theMostUrgentComesFirst() {
        Tracker t = new Tracker();
        Detection[] raw = {d(CAR, 0.9f, 0, 0.1f, 0.3f, 0.3f), d(CAR, 0.8f, 0.5f, 0.1f, 0.9f, 0.7f),
                d(PERSON, 0.6f, 0.4f, 0.1f, 0.5f, 0.2f)};
        PostProcess p = new PostProcess();
        for (int i = 0; i < 3; i++) {
            p.run(raw, raw.length, LABELS, 0.5f);
            t.update(p, i * 100, Tracker.KEEP_MS, 0.5f);
        }
        for (int i = 0; i < t.count; i++) {
            if (t.tracks[i].kind == Kind.PERSON) t.tracks[i].level = AlertLevel.WARNING;
        }
        Scene s = new Scene();
        s.fill(t, 170);
        assertEquals(200, s.seenMs[0]);
        assertEquals(170, s.placedMs);
        assertEquals(3, s.count);
        assertEquals(Kind.PERSON, s.kinds[0]);
        assertEquals("then the nearer one", 0.6f, s.boxes[7] - s.boxes[5], 0.01);
        assertEquals(AlertLevel.NONE, s.levels[1]);
        Scene copy = new Scene();
        s.copyTo(copy);
        for (int i = 0; i < 3; i++) {
            assertEquals(s.ids[i], copy.ids[i]);
            for (int k = 0; k < i; k++) assertNotEquals("each object has its own number", s.ids[i], s.ids[k]);
        }
        assertEquals(170, copy.placedMs);
        assertEquals(200, copy.seenMs[0]);
        assertEquals(0.2f, s.boxes[11] - s.boxes[9], 0.01);
    }
}
