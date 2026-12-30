/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.layout.Layout;
import com.hadesvault.radar.core.layout.LayoutChoice;
import com.hadesvault.radar.core.source.SourceConfig;

import org.junit.Test;

public class BordersTest {
    private static void set(SourceConfig c, int left, int top, int right, int bottom) {
        c.partLeft = left;
        c.partTop = top;
        c.partRight = right;
        c.partBottom = bottom;
    }

    private static String text(SourceConfig c) {
        return c.partLeft + " " + c.partTop + " " + c.partRight + " " + c.partBottom;
    }

    @Test
    public void beginsWithWhatWasFound() {
        Borders b = new Borders(new LayoutChoice(Layout.grid(3, 1), null));
        assertEquals(3, b.count());
        assertEquals(Layout.grid(3, 1).views, b.layout().views);
        Borders six = new Borders(new LayoutChoice(Layout.grid(3, 2), null));
        assertEquals("more than the sides of a car", 2, six.count());
        assertFalse(new Borders(null).overlap());
    }

    @Test
    public void oneToFourFrames() {
        Borders b = new Borders(null);
        b.add();
        assertEquals("the new one is moved next", 2, b.marked());
        b.add();
        assertFalse(b.mayAdd());
        while (b.mayRemove()) b.remove();
        assertEquals(1, b.count());
        assertEquals(0, b.marked());
    }

    @Test
    public void anEdgeThatIsNearlyRightIsPutThere() {
        Borders b = new Borders(null);
        set(b.frame(0), 0, 0, 713, 1000);
        b.mark(1);
        set(b.now(), 720, 9, 991, 341);
        assertFalse(b.overlap());
        b.snap();
        assertEquals("the other frame, the edges of the picture and its third", "713 0 1000 333", text(b.now()));
        set(b.now(), 800, 100, 950, 220);
        b.snap();
        assertEquals("nothing is near", "800 100 950 220", text(b.now()));
        assertEquals(2, b.layout().views.size());
    }

    @Test
    public void aSmallPictureInsideALargeOneIsNotTakenTwice() {
        Borders b = new Borders(null);
        set(b.frame(0), 0, 0, 1000, 1000);
        assertTrue(b.overlap());
        assertThrows(IllegalArgumentException.class, b::layout);
        set(b.frame(0), 0, 0, 667, 1000);
        assertFalse(b.overlap());
    }
}
