/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.outside.ViewChoice.View;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Views, sizes, window place and values from other apps. */
public class ChoiceTest {
    private static List<View> views(boolean rearLive) {
        return Arrays.asList(new View("f", Place.FRONT, true), new View("r", Place.REAR, rearLive),
                new View("l", Place.LEFT, true), new View("t", Place.TOP, true), new View("i", Place.INSIDE, true));
    }

    private static int one(boolean rearLive, String alert, boolean reversing) {
        return ViewChoice.pick(views(rearLive), alert, reversing, 1).get(0);
    }

    @Test
    public void oneViewIsTheMostImportant() {
        assertEquals(3, one(true, null, false));
        assertEquals(1, one(true, null, true));
        assertEquals(2, one(true, "l", true));
        assertEquals(3, one(false, "r", false));
        // The missing rear picture is told, not replaced by another view.
        assertEquals(1, one(false, null, true));
    }

    @Test
    public void insideViewIsNeverShown() {
        assertEquals(Arrays.asList(0, 1, 2, 3), ViewChoice.pick(views(true), "i", false, 8));
        List<View> only = Collections.singletonList(new View("i", Place.INSIDE, true));
        assertTrue(ViewChoice.pick(only, "i", true, 4).isEmpty());
    }

    @Test
    public void moreViewsKeepTheirOrder() {
        assertEquals(Arrays.asList(0, 3), ViewChoice.pick(views(false), null, false, 2));
        assertEquals(Arrays.asList(1, 3), ViewChoice.pick(views(false), null, true, 2));
    }

    @Test
    public void grid() {
        assertEquals(4, ViewChoice.room(800, 480));
        assertEquals(4, ViewChoice.room(400, 240));
        assertEquals("small cards", 1, ViewChoice.room(280, 200));
        assertEquals(1, ViewChoice.room(64, 64));
        assertEquals(2, ViewChoice.room(380, 200));
        assertEquals(2, ViewChoice.room(200, 300));
        assertEquals("a low and wide card", 4, ViewChoice.room(800, 130));
        assertEquals(4, ViewChoice.columns(4, 800, 130));
        assertEquals(2, ViewChoice.columns(4, 800, 480));
        assertEquals(1, ViewChoice.columns(1, 800, 480));
        assertEquals(2, ViewChoice.columns(2, 800, 480));
        assertEquals(1, ViewChoice.columns(2, 480, 800));
        assertEquals(1, ViewChoice.columns(3, 480, 800));
        assertEquals(2, ViewChoice.columns(3, 800, 480));
        assertEquals(1, ViewChoice.rows(2, 2));
        assertEquals(2, ViewChoice.rows(3, 2));
        assertEquals(1, ViewChoice.rows(0, 1));
    }

    @Test
    public void windowStaysOnTheScreenAndOffTheReadPart() {
        List<int[]> none = new ArrayList<>();
        assertEquals(584L << 32 | 330, WindowSpot.place(Integer.MAX_VALUE, Integer.MAX_VALUE, 216, 150, 800, 480, none));
        assertEquals(0, WindowSpot.place(-50, -50, 216, 150, 800, 480, none));
        assertEquals(0, WindowSpot.place(5, 5, 900, 500, 800, 480, none));
        List<int[]> right = Collections.singletonList(new int[]{400, 0, 800, 480});
        assertEquals(330, WindowSpot.place(600, 300, 216, 150, 800, 480, right));
        List<int[]> all = Collections.singletonList(new int[]{0, 0, 800, 480});
        assertEquals(-1, WindowSpot.place(600, 300, 216, 150, 800, 480, all));
        // Side by side is not covered.
        assertEquals(184L << 32 | 9, WindowSpot.place(184, 9, 216, 150, 800, 480, right));
    }

    @Test
    public void windowStaysOffTheFixedPlaceToo() {
        SourceConfig c = new SourceConfig("screen:1");
        c.partRight = 300;
        c.partBottom = 300;
        c.anchorLeft = 900;
        c.anchorTop = 900;
        c.anchorRight = 1000;
        c.anchorBottom = 1000;
        List<int[]> parts = new ArrayList<>();
        WindowSpot.keepFree(parts, new SourceConfig("cam:0"), 800, 480);
        assertTrue(parts.isEmpty());
        WindowSpot.keepFree(parts, c, 800, 480);
        // The corner at the lower right is the usual place; now the next free one is taken.
        assertEquals(330, WindowSpot.place(Integer.MAX_VALUE, Integer.MAX_VALUE, 216, 150, 800, 480, parts));
    }

    @Test
    public void widgetSizes() {
        assertFalse(WidgetSize.of(0).last);
        assertFalse(WidgetSize.of(40).picture);
        assertTrue(WidgetSize.of(110).last);
        assertFalse(WidgetSize.of(110).picture);
        assertTrue(WidgetSize.of(180).picture);
    }

    @Test
    public void surfaceSizes() {
        assertTrue(PanelLimits.size(800, 480));
        assertTrue(PanelLimits.size(1920, 1200));
        assertFalse(PanelLimits.size(0, 480));
        assertFalse(PanelLimits.size(-800, -480));
        assertFalse(PanelLimits.size(2048, 2048));
        assertFalse(PanelLimits.size(2049, 100));
        assertFalse(PanelLimits.size(Integer.MAX_VALUE, Integer.MAX_VALUE));
        assertFalse(PanelLimits.size(Integer.MIN_VALUE, Integer.MIN_VALUE));
    }

    @Test
    public void namesOfAppsCannotChangeTheQuestion() {
        assertEquals("My Launcher", PanelLimits.label("  My\n\n Launcher "));
        assertEquals("abc", PanelLimits.label("a\u202Eb\u200B\u0000c\uFEFF"));
        assertEquals("", PanelLimits.label(null));
        assertEquals("", PanelLimits.label("\u2028\u200F"));
        assertEquals("a", PanelLimits.label("a\uD800"));
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 5000; i++) big.append('x');
        assertEquals(40, PanelLimits.label(big).length());
    }
}
