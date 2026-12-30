/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.layout;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Views with borders that the user has set. */
public class ViewPartTest {
    private static final ViewPart LARGE = ViewPart.of(0, 0, 700, 1000), SMALL = ViewPart.of(700, 40, 1000, 390);

    @Test
    public void evenBordersAreTheSameAsBefore() {
        for (ViewPart p : Layout.grid(3, 4).views) {
            int[] t = p.thousandths();
            ViewPart again = ViewPart.of(t[0], t[1], t[2], t[3]);
            assertEquals(p, again);
            assertEquals(p.hashCode(), again.hashCode());
            assertTrue(again.even());
            assertEquals(p.shape(1920, 1080), again.shape(1920, 1080), 0);
        }
        assertFalse(SMALL.even());
        assertArrayEquals(new int[]{700, 40, 1000, 390}, SMALL.thousandths());
        assertEquals(300 * 1920f / (350 * 1080), SMALL.shape(1920, 1080), 0.001);
    }

    @Test
    public void nothingTooSmallOrOutside() {
        int[][] wrong = {{-1, 0, 500, 500}, {0, 0, 1001, 500}, {0, 0, 49, 500}, {0, 500, 500, 540}, {500, 0, 400, 500}};
        for (int[] w : wrong) assertThrows(IllegalArgumentException.class, () -> ViewPart.of(w[0], w[1], w[2], w[3]));
    }

    /** What lies in two views would be seen on two sides of the car. */
    @Test
    public void noViewLiesOverAnother() {
        assertFalse(LARGE.overlaps(SMALL) || SMALL.overlaps(LARGE));
        ViewPart wide = ViewPart.of(0, 0, 701, 1000);
        assertTrue(wide.overlaps(SMALL) && SMALL.overlaps(wide) && ViewPart.WHOLE.overlaps(SMALL));
        assertThrows(IllegalArgumentException.class, () -> Layout.of(Arrays.asList(wide, SMALL)));
        assertThrows(IllegalArgumentException.class, () -> Layout.of(Collections.emptyList()));
        assertThrows(IllegalArgumentException.class, () -> Layout.of(Arrays.asList(SMALL, ViewPart.of(700, 40, 1000, 390))));
        assertThrows(IllegalArgumentException.class, () -> Layout.of(Layout.grid(3, 2).views));
    }

    @Test
    public void whatTheUserHasDrawnIsSaved() {
        LayoutChoice c = new LayoutSession().divided(Layout.of(Arrays.asList(SMALL, LARGE)));
        assertEquals("from above", Arrays.asList(LARGE, SMALL), Arrays.asList(c.views.get(0).part, c.views.get(1).part));
        c.place(c.views.get(0), Place.FRONT);
        c.place(c.views.get(1), Place.REAR);
        List<SourceConfig> all = c.confirmed("dvr/@", 1920, 1080);
        SourceConfig rear = all.get(1);
        assertEquals("700 40 1000 390", rear.partLeft + " " + rear.partTop + " " + rear.partRight + " " + rear.partBottom);
        assertEquals(152, rear.shape);
        assertTrue(rear.mirror && rear.laid && rear.checked);
        assertFalse(rear.measured());
    }
}
