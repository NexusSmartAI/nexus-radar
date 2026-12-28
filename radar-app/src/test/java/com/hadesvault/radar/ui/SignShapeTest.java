/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

public class SignShapeTest {
    /** Canvas angles go clockwise from the right side: 90 is below, so the rear. */
    @Test
    public void eachSideHasItsOwnDirection() {
        assertEquals(270, middle(Place.FRONT));
        assertEquals(0, middle(Place.RIGHT));
        assertEquals(90, middle(Place.REAR));
        assertEquals(180, middle(Place.LEFT));
    }

    @Test
    public void sidesDoNotTouch() {
        for (Place p : new Place[]{Place.FRONT, Place.RIGHT, Place.REAR, Place.LEFT}) {
            assertTrue(SignShape.sweep(p) > 45 && SignShape.sweep(p) < 90);
        }
        assertEquals(360, SignShape.sweep(Place.TOP));
        assertEquals(0, SignShape.sweep(Place.INSIDE));
    }

    private static int middle(Place p) {
        return (SignShape.start(p) + SignShape.sweep(p) / 2) % 360;
    }
}
