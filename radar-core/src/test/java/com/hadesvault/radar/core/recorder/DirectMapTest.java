/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.hadesvault.radar.core.detect.DirectMap;
import com.hadesvault.radar.core.detect.WideView;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.RawFrame;
import com.hadesvault.radar.core.source.SourceConfig;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Random;

/** The short way to the strip, with pictures of the size and the forms of the first player. */
public class DirectMapTest {
    private static final int W = 1920, H = 1080, STRIDE = 1984, SLICE = 1088;

    /** Soft waves of light and colour, different in each view and not the same from left to right. */
    private static Yuv picture(int form, boolean full, int shift) {
        ByteBuffer b = ByteBuffer.allocateDirect(STRIDE * SLICE * 3 / 2);
        int after = STRIDE * SLICE;
        int quarter = STRIDE / 2 * SLICE / 2;
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                b.put(y * STRIDE + x, (byte) (125 + 90 * Math.sin((x + shift) / 37.0 + y / 90.0)));
                if ((x | y) % 2 != 0) continue;
                byte u = (byte) (128 + 60 * Math.sin(x / 210.0));
                byte v = (byte) (128 + 60 * Math.cos(y / 170.0 + x / 400.0));
                if (form == Yuv.SEMI) {
                    b.put(after + y / 2 * STRIDE + x, u);
                    b.put(after + y / 2 * STRIDE + x + 1, v);
                } else {
                    b.put(after + y / 2 * (STRIDE / 2) + x / 2, u);
                    b.put(after + quarter + y / 2 * (STRIDE / 2) + x / 2, v);
                }
            }
        }
        Yuv out = new Yuv();
        out.fullRange = full;
        assertTrue(out.memory(b, 0, b.capacity(), form, STRIDE, SLICE, 0, 0));
        return out;
    }

    private static RecorderPicture shown(Yuv yuv, int w, int h) {
        RecorderPicture p = new RecorderPicture();
        p.set(new FakeDecoder(0) {
            @Override
            public Yuv picture() {
                return yuv;
            }
        }, w, h, 1234, 0);
        return p;
    }

    private static byte[] usual(WideView view, RawFrame frame) {
        byte[] picture = new byte[WideView.FROM_W * WideView.FROM_H * 3];
        byte[] strip = new byte[WideView.W * WideView.H * 3];
        frame.rgb(picture, WideView.FROM_W, WideView.FROM_H);
        view.fill(picture, strip);
        return strip;
    }

    private static double difference(byte[] a, byte[] b) {
        double sum = 0;
        for (int i = 0; i < a.length; i++) sum += Math.abs((a[i] & 0xFF) - (b[i] & 0xFF));
        return sum / a.length;
    }

    @Test
    public void givesTheSameStripAsTheUsualWay() {
        for (int form : new int[]{Yuv.SEMI, Yuv.PLANAR}) {
            for (boolean full : new boolean[]{false, true}) {
                RecorderPicture p = shown(picture(form, full, 0), W, H);
                for (Place place : SourceConfig.RECORDER_PLACES) {
                    for (boolean mirror : new boolean[]{false, true}) {
                        ViewFrame f = new ViewFrame(place);
                        f.set(p, mirror);
                        WideView view = WideView.of(place);
                        byte[] strip = new byte[WideView.W * WideView.H * 3];
                        assertTrue(new DirectMap(view).fill(f, strip));
                        String at = form + " " + full + " " + place + " " + mirror;
                        // The usual way reads half a point beside the middle.
                        double d = difference(usual(view, f), strip);
                        assertTrue(at + " " + d, d < 2.5);
                        f.set(p, !mirror);
                        assertTrue(at + ": the test must see a wrong side", difference(usual(view, f), strip) > 10);
                    }
                }
            }
        }
    }

    /** The tables stay, but nothing of the picture before may. */
    @Test
    public void aNewPictureChangesTheWholeStrip() {
        WideView view = WideView.of(Place.LEFT);
        DirectMap map = new DirectMap(view);
        byte[] strip = new byte[WideView.W * WideView.H * 3];
        ViewFrame f = new ViewFrame(Place.LEFT);
        for (int shift : new int[]{0, 60}) {
            // Also another form, as after a new start of the decoder.
            f.set(shown(picture(shift == 0 ? Yuv.SEMI : Yuv.PLANAR, shift != 0, shift), W, H), false);
            assertTrue(map.fill(f, strip));
            assertTrue(difference(usual(view, f), strip) < 2.5);
        }
    }

    @Test
    public void leavesOtherPicturesToTheUsualWay() {
        WideView view = WideView.of(Place.FRONT);
        byte[] strip = new byte[WideView.W * WideView.H * 3];
        Yuv yuv = picture(Yuv.SEMI, false, 0);
        ViewFrame f = new ViewFrame(Place.FRONT);
        DirectMap map = new DirectMap(view);
        f.set(shown(yuv, 1280, 720), false);
        assertFalse("another size", map.fill(f, strip));
        f.set(shown(yuv, W, H), false);
        assertTrue("only that picture", map.fill(f, strip));
        map.close();
        assertFalse(map.fill(f, strip));
        assertFalse("no planes", new DirectMap(view).fill(new Other(f, false), strip));
    }

    /** A decoder can fail once and work again. */
    @Test
    public void onlyFaultsInARowCloseIt() {
        DirectMap map = new DirectMap(WideView.of(Place.FRONT));
        byte[] strip = new byte[WideView.W * WideView.H * 3];
        ViewFrame f = new ViewFrame(Place.FRONT);
        f.set(shown(picture(Yuv.SEMI, false, 0), W, H), false);
        for (int i = 0; i < 5; i++) {
            map.failed();
            map.failed();
            assertTrue("works again", map.fill(f, strip));
        }
        for (int i = 0; i < 3; i++) map.failed();
        assertFalse(map.fill(f, strip));
    }

    /** Real pictures have fine detail and noise, where half a point beside makes single points very different. */
    @Test
    public void fineDetailIsNoFault() {
        byte[] all = new byte[STRIDE * SLICE * 3 / 2];
        Arrays.fill(all, (byte) 128);
        Random random = new Random(3);
        for (int i = 0; i < STRIDE * SLICE; i++) all[i] = (byte) (60 + random.nextInt(140));
        Yuv yuv = new Yuv();
        assertTrue(yuv.memory(ByteBuffer.wrap(all), 0, all.length, Yuv.SEMI, STRIDE, SLICE, 0, 0));
        ViewFrame f = new ViewFrame(Place.REAR);
        f.set(shown(yuv, W, H), true);
        WideView view = WideView.of(Place.REAR);
        byte[] strip = new byte[WideView.W * WideView.H * 3];
        assertTrue(new DirectMap(view).fill(f, strip));
        assertTrue("the test must see single points differ", difference(usual(view, f), strip) > 6);
    }

    /** Its planes say something else than its colours. */
    @Test
    public void aDifferentStripIsNotTaken() {
        ViewFrame f = new ViewFrame(Place.FRONT);
        f.set(shown(picture(Yuv.SEMI, false, 0), W, H), false);
        DirectMap map = new DirectMap(WideView.of(Place.FRONT));
        try {
            map.fill(new Other(f, true), new byte[WideView.W * WideView.H * 3]);
            fail();
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().startsWith("another strip"));
        }
        assertFalse("closed for good", map.fill(f, new byte[WideView.W * WideView.H * 3]));
        assertEquals(960, f.width());
    }

    private static final class Other implements RawFrame {
        private final RawFrame real;
        private final boolean planes;

        Other(RawFrame real, boolean planes) {
            this.real = real;
            this.planes = planes;
        }

        @Override
        public int width() {
            return real.width();
        }

        @Override
        public int height() {
            return real.height();
        }

        @Override
        public void rgb(byte[] out, int width, int height) {
        }

        @Override
        public void grey(byte[] out, int width, int height) {
        }

        @Override
        public void argb(int[] out, int width, int height) {
        }

        @Override
        public Planes planes() {
            return planes ? real.planes() : null;
        }
    }
}
