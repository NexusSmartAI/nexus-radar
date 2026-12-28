/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

import java.nio.ByteBuffer;

public class FrameConverterTest {
    private static final ByteBuffer GREY = grey();

    private static ByteBuffer grey() {
        ByteBuffer b = ByteBuffer.allocateDirect(64);
        while (b.hasRemaining()) b.put((byte) 128);
        b.clear();
        return b;
    }

    /** 4x2 picture with luma 10..80 and 2 bytes of padding in each row. */
    private static ByteBuffer luma() {
        ByteBuffer b = ByteBuffer.allocateDirect(10);
        b.put(new byte[]{10, 20, 30, 40, 99, 99, 50, 60, 70, 80});
        b.clear();
        return b;
    }

    private static int[] run(int turn, boolean mirror, int w, int h) {
        FrameConverter c = new FrameConverter();
        c.prepare(4, 2, 6, 1, 4, 2, turn, mirror, w, h);
        byte[] rgb = new byte[w * h * 3];
        c.convert(luma(), GREY, GREY, rgb);
        int[] red = new int[w * h];
        for (int i = 0; i < red.length; i++) {
            red[i] = rgb[i * 3];
            assertEquals(rgb[i * 3], rgb[i * 3 + 1]);
            assertEquals(rgb[i * 3], rgb[i * 3 + 2]);
        }
        byte[] grey = new byte[w * h];
        c.grey(luma(), grey);
        int[] argb = new int[w * h];
        c.argb(luma(), GREY, GREY, argb);
        for (int i = 0; i < red.length; i++) {
            assertEquals(red[i], grey[i]);
            assertEquals(0xFF000000 | red[i] * 0x10101, argb[i]);
        }
        return red;
    }

    @Test
    public void turnsClockwise() {
        assertArrayEquals(new int[]{10, 20, 30, 40, 50, 60, 70, 80}, run(0, false, 4, 2));
        assertArrayEquals(new int[]{50, 10, 60, 20, 70, 30, 80, 40}, run(90, false, 2, 4));
        assertArrayEquals(new int[]{80, 70, 60, 50, 40, 30, 20, 10}, run(180, false, 4, 2));
        assertArrayEquals(new int[]{40, 80, 30, 70, 20, 60, 10, 50}, run(270, false, 2, 4));
    }

    @Test
    public void mirrorsAfterTurning() {
        assertArrayEquals(new int[]{40, 30, 20, 10, 80, 70, 60, 50}, run(0, true, 4, 2));
        assertArrayEquals(new int[]{10, 50, 20, 60, 30, 70, 40, 80}, run(90, true, 2, 4));
    }

    @Test
    public void scales() {
        assertArrayEquals(new int[]{60, 80}, run(0, false, 2, 1));
    }

    @Test
    public void convertsColours() {
        FrameConverter c = new FrameConverter();
        c.prepare(2, 2, 2, 1, 1, 1, 0, false, 1, 1);
        byte[] rgb = new byte[3];
        // Pure red in full range BT.601.
        c.convert(fill(4, 76), fill(1, 85), fill(1, 255), rgb);
        assertEquals(254, rgb[0] & 0xFF, 2);
        assertEquals(0, rgb[1] & 0xFF, 2);
        assertEquals(0, rgb[2] & 0xFF, 2);
        int[] argb = new int[1];
        c.argb(fill(4, 76), fill(1, 85), fill(1, 255), argb);
        assertEquals((rgb[0] & 0xFF) << 16 | (rgb[1] & 0xFF) << 8 | rgb[2] & 0xFF, argb[0] & 0xFFFFFF);
        c.convert(fill(4, 255), fill(1, 255), fill(1, 255), rgb);
        assertEquals(255, rgb[0] & 0xFF);
        assertEquals(255, rgb[2] & 0xFF);
    }

    private static ByteBuffer fill(int size, int value) {
        ByteBuffer b = ByteBuffer.allocate(size);
        for (int i = 0; i < size; i++) b.put(i, (byte) value);
        return b;
    }

    @Test
    public void refusesTooSmallBuffers() {
        FrameConverter c = new FrameConverter();
        c.prepare(4, 2, 6, 1, 4, 2, 0, false, 4, 2);
        assertThrows(IllegalArgumentException.class, () -> c.convert(fill(9, 0), GREY, GREY, new byte[24]));
        assertThrows(IllegalArgumentException.class, () -> c.convert(luma(), GREY, GREY, new byte[23]));
        assertThrows(IllegalArgumentException.class, () -> c.prepare(4, 2, 6, 1, 4, 2, 45, false, 4, 2));
    }
}
