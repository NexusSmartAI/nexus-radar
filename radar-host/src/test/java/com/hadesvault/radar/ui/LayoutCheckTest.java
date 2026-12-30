/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

public class LayoutCheckTest {
    @Test
    public void eachTapGoesOnToTheNextSide() {
        assertEquals(Place.FRONT, LayoutCheck.next(null));
        assertEquals(Place.REAR, LayoutCheck.next(Place.FRONT));
        assertEquals(Place.LEFT, LayoutCheck.next(Place.REAR));
        assertEquals(Place.RIGHT, LayoutCheck.next(Place.LEFT));
        assertNull(LayoutCheck.next(Place.RIGHT));
    }
}
