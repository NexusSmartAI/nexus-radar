/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.Alert;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.feature.FeatureId;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

/** Symbols of the kinds, and where they stand. */
public class MarksTest {
    private final MarkSpot spot = new MarkSpot();

    private void place(float l, float t, float r, float b) {
        spot.place(l, t, r, b, 400, 300, 40, 72);
    }

    @Test
    public void everyKindHasItsOwnSymbol() {
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i <= Symbols.MOVED; i++) {
            // The two unsure vehicles have one word and one symbol.
            assertEquals("symbol " + i, i != Kind.VEHICLE_OR_CYCLE.ordinal(), seen.add(Symbols.drawable(i)));
        }
        assertFalse(seen.contains(0));
        assertEquals(0, Symbols.drawable(Symbols.NONE));
    }

    @Test
    public void symbolOfAnAlert() {
        assertEquals(Symbols.NONE, Symbols.of(Alert.NONE));
        assertEquals(Kind.DOG.ordinal(),
                Symbols.of(new Alert(AlertLevel.WARNING, FeatureId.CLOSE_OBJECTS, "cam:1", Kind.DOG)));
        assertEquals(Symbols.MOVED, Symbols.of(new Alert(AlertLevel.NOTICE, FeatureId.MOVED_NEAR, "cam:1", null)));
        assertEquals(Symbols.NONE, Symbols.of(new Alert(AlertLevel.NOTICE, FeatureId.LENS, "cam:1", null)));
    }

    @Test
    public void onABigBox() {
        place(100, 50, 300, 250);
        assertTrue(spot.onBox);
        assertEquals("not bigger than the most", 72, spot.size, 0);
        assertEquals(106, spot.left, 0.01);
        assertEquals(56, spot.top, 0.01);
        place(100, 50, 200, 250);
        assertEquals(45, spot.size, 0.01);
    }

    @Test
    public void besideASmallBox() {
        place(100, 100, 120, 160);
        assertFalse(spot.onBox);
        assertEquals(126, spot.left, 0.01);
        assertEquals("in the middle of its height", 110, spot.top, 0.01);
        place(370, 100, 395, 160);
        assertEquals("no room on the right", 324, spot.left, 0.01);
    }

    @Test
    public void alwaysInsideThePicture() {
        for (int x = 0; x <= 400; x += 20) {
            for (int y = 0; y <= 300; y += 20) {
                for (int side : new int[]{5, 60, 390}) {
                    place(x, y, Math.min(400, x + side), Math.min(300, y + side));
                    assertTrue(spot.left >= 0 && spot.left + spot.size <= 400);
                    assertTrue(spot.top >= 0 && spot.top + spot.size <= 300);
                }
            }
        }
        spot.place(0, 0, 30, 20, 30, 20, 40, 72);
        assertEquals("a tiny view", 20, spot.size, 0);
    }
}
