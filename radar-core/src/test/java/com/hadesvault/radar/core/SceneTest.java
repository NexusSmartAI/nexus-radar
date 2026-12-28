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

import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.PostProcess;
import com.hadesvault.radar.core.detect.Tracker;
import com.hadesvault.radar.core.feature.AlertLevel;

import org.junit.Test;

public class SceneTest {
    @Test
    public void theMostUrgentComesFirst() {
        Tracker t = new Tracker();
        Detection[] raw = {d(CAR, 0.9f, 0, 0.1f, 0.3f, 0.3f), d(CAR, 0.8f, 0.5f, 0.1f, 0.9f, 0.7f),
                d(PERSON, 0.6f, 0.4f, 0.1f, 0.5f, 0.2f)};
        PostProcess p = new PostProcess();
        for (int i = 0; i < 3; i++) {
            p.run(raw, raw.length, LABELS, 0.5f);
            t.update(p, i * 100, Tracker.KEEP_MS);
        }
        for (int i = 0; i < t.count; i++) {
            if (t.tracks[i].kind == Kind.PERSON) t.tracks[i].level = AlertLevel.WARNING;
        }
        Scene s = new Scene();
        s.fill(t);
        assertEquals(3, s.count);
        assertEquals(Kind.PERSON, s.kinds[0]);
        assertEquals("then the nearer one", 0.6f, s.boxes[7] - s.boxes[5], 0.01);
        assertEquals(AlertLevel.NONE, s.levels[1]);
        assertEquals(0.2f, s.boxes[11] - s.boxes[9], 0.01);
    }
}
