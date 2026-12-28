/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** Choosing, cutting out and watching parts of the screen. */
public class ScreenPartTest {
    /** 6x4 pixels with two bytes of padding per row; the value of a pixel is 10 * column + row, outside the part 255. */
    private static ByteBuffer screen(int left, int top, int w, int h) {
        ByteBuffer b = ByteBuffer.allocateDirect(4 * 26);
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < 6; x++) {
                boolean in = x >= left && x < left + w && y >= top && y < top + h;
                int at = y * 26 + x * 4;
                b.put(at, (byte) (in ? 10 * x + y : 255));
                b.put(at + 1, (byte) (in ? 100 + x : 255));
                b.put(at + 2, (byte) (in ? 200 + y : 255));
                b.put(at + 3, (byte) 7);
            }
        }
        return b.order(ByteOrder.LITTLE_ENDIAN);
    }

    private static int[] red(int turn, boolean mirror, int w, int h) {
        PartConverter c = new PartConverter();
        c.prepare(26, 4, 1, 2, 3, 2, turn, mirror, w, h);
        byte[] rgb = new byte[w * h * 3];
        ByteBuffer in = screen(1, 2, 3, 2);
        c.rgb(in, rgb);
        int[] argb = new int[w * h];
        c.argb(in, argb);
        byte[] grey = new byte[w * h];
        c.grey(in, grey);
        int[] red = new int[w * h];
        for (int i = 0; i < red.length; i++) {
            red[i] = rgb[i * 3];
            int g = rgb[i * 3 + 1] & 0xFF;
            int b = rgb[i * 3 + 2] & 0xFF;
            assertEquals("column", 100 + red[i] / 10, g);
            assertEquals("row", 200 + red[i] % 10, b);
            assertEquals(0xFF000000 | red[i] << 16 | g << 8 | b, argb[i]);
            assertEquals((77 * red[i] + 150 * g + 29 * b) >> 8, grey[i] & 0xFF);
        }
        return red;
    }

    @Test
    public void cutsTurnsAndMirrors() {
        assertArrayEquals(new int[]{12, 22, 32, 13, 23, 33}, red(0, false, 3, 2));
        assertArrayEquals(new int[]{32, 22, 12, 33, 23, 13}, red(0, true, 3, 2));
        assertArrayEquals(new int[]{13, 12, 23, 22, 33, 32}, red(90, false, 2, 3));
        assertArrayEquals(new int[]{33, 23, 13, 32, 22, 12}, red(180, false, 3, 2));
        assertArrayEquals(new int[]{32, 33, 22, 23, 12, 13}, red(270, false, 2, 3));
        assertArrayEquals("other size", new int[]{23}, red(0, false, 1, 1));
        assertEquals(24, red(0, false, 6, 4).length);
    }

    @Test
    public void refusesWrongSizes() {
        PartConverter c = new PartConverter();
        assertThrows(IllegalArgumentException.class, () -> c.prepare(24, 4, 4, 0, 3, 2, 0, false, 3, 2));
        assertThrows(IllegalArgumentException.class, () -> c.prepare(24, 4, 0, 0, 3, 2, 45, false, 3, 2));
        c.prepare(26, 4, 0, 0, 6, 5, 0, false, 3, 2);
        assertThrows(IllegalArgumentException.class, () -> c.grey(screen(0, 0, 6, 4), new byte[6]));
        c.prepare(26, 4, 0, 0, 6, 4, 0, false, 3, 2);
        assertThrows(IllegalArgumentException.class, () -> c.grey(screen(0, 0, 6, 4), new byte[5]));
    }

    @Test
    public void frameIsOverAfterTheCall() {
        SourceConfig s = new SourceConfig("screen:1");
        s.partLeft = 500;
        s.turn = 90;
        PartFrame f = new PartFrame();
        f.set(screen(3, 0, 3, 4), 26, 4, 6, 4, s);
        assertEquals(4, f.width());
        assertEquals(3, f.height());
        byte[] grey = new byte[12];
        f.grey(grey, 4, 3);
        for (byte g : grey) assertTrue("nothing from beside the part", (g & 0xFF) < 200);
        f.end();
        assertThrows(IllegalStateException.class, () -> f.grey(grey, 4, 3));
    }

    @Test
    public void aDrawnFrameBecomesAPart() {
        SourceConfig c = new SourceConfig("screen:1");
        c.checked = true;
        ScreenArea.set(c, 512, 450, 256, 150, 1024, 600);
        assertArrayEquals(new int[]{250, 250, 500, 750},
                new int[]{c.partLeft, c.partTop, c.partRight, c.partBottom});
        assertFalse("must be confirmed again", c.checked);
        assertArrayEquals(new int[]{256, 150, 256, 300}, ScreenArea.pixels(c, 1024, 600));
        ScreenArea.set(c, -50, 599, 5000, 599, 1024, 600);
        assertEquals(0, c.partLeft);
        assertEquals(1000, c.partRight);
        assertEquals("not too small", SourceConfig.MIN_PART, c.partBottom - c.partTop);
        SourceConfig before = c.copy();
        ScreenArea.set(c, 0, 0, 10, 10, 0, 0);
        assertTrue(before.same(c));
    }

    @Test
    public void partsStayInsideThePicture() {
        Random r = new Random(5);
        for (int i = 0; i < 5000; i++) {
            SourceConfig c = new SourceConfig("screen:1");
            c.partLeft = r.nextInt(1200) - 100;
            c.partTop = r.nextInt(1200) - 100;
            c.partRight = r.nextInt(1200) - 100;
            c.partBottom = r.nextInt(1200) - 100;
            c.clean();
            int w = 1 + r.nextInt(300);
            int h = 1 + r.nextInt(300);
            int[] p = ScreenArea.pixels(c, w, h);
            assertTrue(p[0] >= 0 && p[1] >= 0 && p[2] > 0 && p[3] > 0 && p[0] + p[2] <= w && p[1] + p[3] <= h);
        }
    }

    @Test
    public void capturesNoMoreThanNeeded() {
        SourceConfig whole = new SourceConfig("screen:1");
        assertEquals("small screens stay", 800L << 32 | 480,
                ScreenArea.captureSize(Arrays.asList(part(500, 500)), 800, 480));
        long big = ScreenArea.captureSize(Arrays.asList(whole), 1920, 1080);
        assertEquals(960L << 32 | 540, big);
        assertEquals("the smallest part decides", 1920L << 32 | 1080,
                ScreenArea.captureSize(Arrays.asList(whole, part(200, 200)), 1920, 1080));
        assertEquals(0, ScreenArea.captureSize(new ArrayList<>(), 1920, 1080));
        assertEquals(0, ScreenArea.captureSize(Arrays.asList(whole), 0, 0));
    }

    private static SourceConfig part(int w, int h) {
        SourceConfig c = new SourceConfig("screen:2");
        c.partRight = w;
        c.partBottom = h;
        return c;
    }

    @Test
    public void newPartsGetFreeNumbers() {
        List<SourceConfig> known = new ArrayList<>();
        known.add(new SourceConfig("cam:1"));
        known.add(new SourceConfig("screen:1"));
        known.add(new SourceConfig("screen:3"));
        assertEquals("screen:2", ScreenArea.create(known).id);
        for (int i = 1; i <= 99; i++) known.add(new SourceConfig("screen:" + i));
        assertNull(ScreenArea.create(known));
    }

    private static byte[] filled(int value) {
        byte[] b = new byte[PartWatch.W * PartWatch.H];
        Arrays.fill(b, (byte) value);
        return b;
    }

    @Test
    public void findsAProtectedWindow() {
        PartWatch w = new PartWatch();
        assertEquals("a short black picture is normal", PartWatch.State.LIVE, w.look(filled(0), 0));
        assertEquals(PartWatch.State.LIVE, w.look(filled(0), PartWatch.BLACK_MS - 1));
        assertEquals(PartWatch.State.BLACK, w.look(filled(0), PartWatch.BLACK_MS));
        assertEquals(PartWatch.State.BLACK, w.look(filled(0), 60_000));
        byte[] drawing = filled(0);
        drawing[100] = (byte) 200;
        assertEquals("anything drawn ends it", PartWatch.State.LIVE, w.look(drawing, 60_100));
        w.look(filled(0), 60_200);
        w.restart();
        assertEquals("a new capture starts again", PartWatch.State.LIVE, w.look(filled(0), 99_000));
    }

    @Test
    public void findsAStillPart() {
        PartWatch w = new PartWatch();
        byte[] p = filled(90);
        w.look(p, 0);
        assertEquals(PartWatch.State.LIVE, w.look(p, PartWatch.STILL_MS - 1));
        assertEquals(PartWatch.State.STILL, w.look(p, PartWatch.STILL_MS));
        p[7]++;
        assertEquals("one step of noise is enough", PartWatch.State.LIVE, w.look(p, PartWatch.STILL_MS + 50));
        Random r = new Random(1);
        for (long t = 5_000; t < 30_000; t += 100) {
            byte[] dark = filled(2);
            dark[r.nextInt(dark.length)] = 9;
            assertEquals("a dark street is not a black window", PartWatch.State.LIVE, w.look(dark, t));
        }
    }
}
