/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.layout.FrameLuma;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.RawFrame;
import com.hadesvault.radar.core.source.SourceConfig;

import org.junit.Test;

import java.nio.ByteBuffer;

/** Each view is a brightness step from left to right with a colour of its own. */
public class PictureTest {
    private static final int W = 64, H = 64, STRIDE = 80, SLICE = 72;
    private static final Place[] ALL = SourceConfig.RECORDER_PLACES;
    /** U and V for front, rear, left, right. */
    private static final int[][] COLOURS = {{128, 128}, {90, 200}, {200, 90}, {60, 60}};

    private static int bright(int x) {
        return 40 + x % (W / 2) * 5;
    }

    private static int view(int x, int y) {
        return (y < H / 2 ? 0 : 2) + (x < W / 2 ? 0 : 1);
    }

    private static Yuv memory(int form, int offset) {
        boolean tiles = form == Yuv.MTK_TILES;
        int slice = tiles ? 64 : SLICE;
        ByteBuffer b = ByteBuffer.allocateDirect(offset + STRIDE * slice * 3 / 2);
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int[] c = COLOURS[view(x, y)];
                int after = offset + STRIDE * slice;
                int quarter = STRIDE / 2 * slice / 2;
                if (tiles) {
                    b.put(offset + y / 32 * (STRIDE / 16) * 512 + x / 16 * 512 + y % 32 * 16 + x % 16, (byte) bright(x));
                    int at = after + y / 2 / 16 * (STRIDE / 16) * 256 + x / 16 * 256 + y / 2 % 16 * 16 + x % 16;
                    b.put(at, (byte) c[x % 2]);
                    continue;
                }
                b.put(offset + y * STRIDE + x, (byte) bright(x));
                int small = y / 2 * (STRIDE / 2) + x / 2;
                if (form == Yuv.SEMI) {
                    b.put(after + y / 2 * STRIDE + x, (byte) c[x % 2]);
                } else {
                    b.put(after + small + (form == Yuv.MTK_YV12 ? quarter : 0), (byte) c[0]);
                    b.put(after + small + (form == Yuv.MTK_YV12 ? 0 : quarter), (byte) c[1]);
                }
            }
        }
        Yuv out = new Yuv();
        out.fullRange = true;
        assertTrue(out.memory(b, offset, b.capacity() - offset, form, STRIDE, slice, 0, 0));
        return out;
    }

    private static Decoder decoder(Yuv yuv) {
        return new FakeDecoder(0) {
            @Override
            public Yuv picture() {
                return yuv;
            }
        };
    }

    @Test
    public void everyFormOfMemoryGivesTheFourViews() {
        for (int form : new int[]{Yuv.PLANAR, Yuv.SEMI, Yuv.MTK_YV12, Yuv.MTK_TILES}) {
            RecorderPicture p = new RecorderPicture();
            p.set(decoder(memory(form, 48)), W, H, 1234, 0);
            for (int i = 0; i < 4; i++) {
                ViewFrame f = new ViewFrame(ALL[i]);
                boolean mirror = ALL[i] == Place.REAR;
                f.set(p, mirror);
                assertEquals(W / 2, f.width());
                assertEquals(H / 2, f.height());
                assertEquals(1234, f.takenMs());
                int[] argb = new int[W / 2 * H / 2];
                f.argb(argb, W / 2, H / 2);
                assertFalse(f.read());
                byte[] rgb = new byte[argb.length * 3];
                f.rgb(rgb, W / 2, H / 2);
                assertTrue(f.detected());
                for (int n = 0; n < argb.length; n++) {
                    int x = n % (W / 2);
                    int light = bright(mirror ? W / 2 - 1 - x : x);
                    int u = COLOURS[i][0] - 128;
                    int v = COLOURS[i][1] - 128;
                    String at = form + " " + ALL[i] + " " + n;
                    assertEquals(at, limit(light + 1.402 * v), argb[n] >> 16 & 0xFF, 1);
                    assertEquals(at, limit(light - 0.344 * u - 0.714 * v), argb[n] >> 8 & 0xFF, 1);
                    assertEquals(at, limit(light + 1.772 * u), argb[n] & 0xFF, 1);
                    assertEquals(argb[n] >> 8 & 0xFF, rgb[n * 3 + 1] & 0xFF);
                }
            }
        }
    }

    @Test
    public void sixteenBitsShowTheSamePicture() {
        for (int form : new int[]{Yuv.PLANAR, Yuv.SEMI}) {
            for (int size : new int[]{W / 2, W / 4, 13}) {
                RecorderPicture p = new RecorderPicture();
                p.set(decoder(memory(form, 0)), W, H, 1, 0);
                ViewFrame f = new ViewFrame(Place.REAR);
                f.set(p, true);
                int[] argb = new int[size * size];
                f.argb(argb, size, size);
                short[] small = new short[size * size];
                assertTrue(f.rgb565(small, size, size));
                assertFalse("only shown, not looked at", f.read());
                for (int i = 0; i < argb.length; i++) {
                    // The pattern adds up to 6 before the last three bits are cut off.
                    assertEquals(argb[i] >> 16 & 0xFF, (small[i] >> 11 & 31) * 8, 8);
                    assertEquals(argb[i] >> 8 & 0xFF, (small[i] >> 5 & 63) * 4, 8);
                    assertEquals(argb[i] & 0xFF, (small[i] & 31) * 8, 8);
                }
            }
        }
    }

    /** The set-up reads single rows of the whole picture. */
    @Test
    public void givesTheRowsForTheSetUp() {
        SourceConfig c = SourceConfig.recorder(Place.FRONT);
        c.laid = true;
        c.partRight = c.partBottom = 1000;
        for (int form : new int[]{Yuv.PLANAR, Yuv.SEMI, Yuv.MTK_YV12, Yuv.MTK_TILES}) {
            RecorderPicture p = new RecorderPicture();
            p.set(decoder(memory(form, 0)), W, H, 0, 0);
            ViewFrame f = new ViewFrame(c);
            f.set(p, false);
            FrameLuma l = new FrameLuma(f);
            assertEquals(W, l.width());
            byte[] row = new byte[W];
            for (int y = 0; y < H; y += 7) {
                l.row(y, row);
                for (int x = 0; x < W; x++) assertEquals(bright(x), row[x] & 0xFF, 1);
            }
        }
    }

    /** The detection can take its strip from there without a colour picture in between. Tiles are slow to read by rows. */
    @Test
    public void theRowsOfAViewAreThereAsTheyLieInTheMemory() {
        for (int form : new int[]{Yuv.PLANAR, Yuv.SEMI, Yuv.MTK_YV12}) {
            RecorderPicture p = new RecorderPicture();
            p.set(decoder(memory(form, 48)), W, H, 1, 0);
            for (int i = 0; i < 4; i++) {
                ViewFrame f = new ViewFrame(ALL[i]);
                f.set(p, ALL[i] == Place.REAR);
                RawFrame.Planes planes = f.planes();
                assertTrue("a look uses this picture", f.detected());
                assertEquals(ALL[i] == Place.REAR, planes.mirrored());
                assertTrue(planes.fullRange());
                byte[] y = new byte[W / 2], u = new byte[W / 2], v = new byte[W / 2];
                planes.luma(2, 4, 10, y);
                planes.chroma(2, 4, 5, u, v);
                for (int n = 0; n < 10; n++) assertEquals("not turned around", bright(4 + n), y[n] & 0xFF);
                for (int n = 0; n < 5; n++) {
                    assertEquals(COLOURS[i][0], u[n * planes.step()] & 0xFF);
                    assertEquals(COLOURS[i][1], v[n * planes.step()] & 0xFF);
                }
            }
        }
        RecorderPicture p = new RecorderPicture();
        p.set(decoder(memory(Yuv.MTK_TILES, 48)), W, H, 1, 0);
        ViewFrame f = new ViewFrame(Place.FRONT);
        f.set(p, false);
        assertNull(f.planes());
    }

    /** Views of any size: three below each other, and one large beside three small ones. */
    @Test
    public void aViewCanLieAnywhere() {
        SourceConfig c = SourceConfig.recorder(Place.LEFT);
        c.laid = true;
        c.partLeft = 667;
        c.partTop = 333;
        c.partRight = 1000;
        c.partBottom = 667;
        RecorderPicture p = new RecorderPicture();
        p.set(decoder(memory(Yuv.PLANAR, 0)), W, H, 0, 0);
        ViewFrame f = new ViewFrame(c);
        f.set(p, false);
        // 64 points: from 42 to the edge, and rows 20 to 42. Colours lie in pairs, so all is even.
        assertEquals(22, f.width());
        assertEquals(22, f.height());
        byte[] grey = new byte[22 * 22];
        f.grey(grey, 22, 22);
        for (int i = 0; i < grey.length; i++) assertEquals(bright(42 + i % 22), grey[i] & 0xFF, 1);

        c.partLeft = c.partTop = 0;
        c.partRight = c.partBottom = 1000;
        f = new ViewFrame(c);
        f.set(p, false);
        assertEquals(W, f.width());
        assertEquals(H, f.height());
    }

    private static double limit(double v) {
        return Math.max(0, Math.min(255, v));
    }

    @Test
    public void smallPicturesStayInsideTheirView() {
        RecorderPicture p = new RecorderPicture();
        p.set(decoder(memory(Yuv.PLANAR, 0)), W, H, 0, 0);
        ViewFrame f = new ViewFrame(Place.LEFT);
        f.set(p, false);
        byte[] grey = new byte[10 * 6];
        f.grey(grey, 10, 6);
        for (int x = 1; x < 10; x++) assertTrue((grey[x] & 0xFF) > (grey[x - 1] & 0xFF));
        assertEquals(grey[3], grey[53]);
        assertTrue(f.read());
        assertFalse(f.detected());
    }

    @Test
    public void videoBrightnessIsStretched() {
        Yuv y = memory(Yuv.PLANAR, 0);
        y.fullRange = false;
        RecorderPicture p = new RecorderPicture();
        p.set(decoder(y), W, H, 0, 0);
        ViewFrame f = new ViewFrame(Place.FRONT);
        f.set(p, false);
        byte[] grey = new byte[W / 2 * H / 2];
        f.grey(grey, W / 2, H / 2);
        assertEquals(Math.round((40 - 16) * 255 / 219.0), grey[0] & 0xFF);
    }

    @Test
    public void anUnknownFormIsRefused() {
        ByteBuffer b = ByteBuffer.allocate(1000);
        assertFalse(new Yuv().memory(b, 0, 1000, 0x7F000789, 16, 16, 0, 0));
        assertFalse(new Yuv().memory(b, 0, 1000, Yuv.PLANAR, 160, 160, 0, 0));
        assertFalse(new Yuv().memory(b, 0, 1000, Yuv.PLANAR, 0, 0, 0, 0));
    }
}
