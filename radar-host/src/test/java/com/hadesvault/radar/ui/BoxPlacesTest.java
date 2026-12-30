/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;

import org.junit.Test;

public class BoxPlacesTest {
    private final BoxPlaces places = new BoxPlaces();

    /** One car whose left edge is at x; it is 0.2 wide and high. */
    private static Scene scene(long placed, float x) {
        Scene s = new Scene();
        s.count = 1;
        s.placedMs = placed;
        s.seenMs[0] = placed;
        s.ids[0] = 7;
        s.kinds[0] = Kind.CAR;
        s.levels[0] = AlertLevel.NONE;
        float[] b = {x, 0.4f, x + 0.2f, 0.6f};
        System.arraycopy(b, 0, s.boxes, 0, 4);
        return s;
    }

    /** The engine has moved them already; a second time would be wrong. */
    @Test
    public void theBoxesStayWhereTheEngineHasPutThem() {
        Scene last = null;
        for (int i = 0; i <= 10; i++) places.take(last = scene(1000 + i * 100, 0.05f * i));
        assertEquals(1, places.strength(2150), 0);
        assertArrayEquals(last.boxes, places.scene().boxes, 0);
    }

    @Test
    public void oldBoxesGetPaleAndVanish() {
        places.take(scene(1000, 0.1f));
        assertEquals(1, places.strength(1000 + BoxPlaces.PALE_MS), 0);
        float pale = places.strength(1800);
        assertTrue(pale < 0.7f && pale > 0.4f);
        assertEquals(0, places.strength(1001 + BoxPlaces.LATE_MS), 0);
        assertEquals("a bit older picture", 1, places.strength(900), 0);
        assertEquals("a much older one", 0, places.strength(-1), 0);
    }

    @Test
    public void tellsWhenNothingHasChanged() {
        assertFalse(places.take(new Scene()));
        assertTrue(places.take(scene(1000, 0.1f)));
        assertTrue("the last box goes", places.take(new Scene()));
        assertFalse(places.take(new Scene()));
    }

    @Test
    public void nearThingsLookNear() {
        assertEquals(AlertLevel.NONE, BoxPainter.look(AlertLevel.NONE, Kind.CAR, 0.2f));
        assertEquals(AlertLevel.NOTICE, BoxPainter.look(AlertLevel.NONE, Kind.CAR, 0.4f));
        assertEquals("a dog is small", AlertLevel.NOTICE, BoxPainter.look(AlertLevel.NONE, Kind.DOG, 0.2f));
        assertEquals(AlertLevel.DANGER, BoxPainter.look(AlertLevel.DANGER, Kind.CAR, 0.1f));
        assertEquals("a sign is never near", AlertLevel.NONE, BoxPainter.look(AlertLevel.NONE, Kind.ROAD_SIGN, 0.4f));
    }
}
