/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

import java.nio.FloatBuffer;

/** Made-up answers in the form that the model gives them. */
public class YoloxOutputTest {
    private static final LabelMap LABELS = LabelMap.parse("person\nbicycle\ncar");
    private static final int LINE = 5 + 3;
    private final YoloxOutput output = new YoloxOutput(416, 416, LABELS);
    private final float[] answer = new float[output.lines * LINE];
    private final Detection[] out = Detection.array(4);

    /** Middle and size in pixels of the input; the cell with step 16 answers. */
    private void put(float x, float y, float w, float h, int label, float object, float score) {
        int column = (int) (x / 16);
        int row = (int) (y / 16);
        int at = (52 * 52 + row * 26 + column) * LINE;
        answer[at] = x / 16 - column;
        answer[at + 1] = y / 16 - row;
        answer[at + 2] = (float) Math.log(w / 16);
        answer[at + 3] = (float) Math.log(h / 16);
        answer[at + 4] = object;
        answer[at + 5 + label] = score;
    }

    private int read(int width, int height) throws DetectorException {
        return output.read(FloatBuffer.wrap(answer), width, height, out);
    }

    @Test
    public void lines() {
        assertEquals(3549, YoloxOutput.lines(416, 416));
        assertEquals(1, new YoloxOutput(32, 32, LabelMap.parse("person")).lines - 16 - 4);
    }

    @Test
    public void boxesAreSharesOfThePicture() throws DetectorException {
        put(208, 104, 104, 52, 2, 0.9f, 0.8f);
        assertEquals(1, read(416, 416));
        assertEquals(2, out[0].label);
        assertEquals(0.72f, out[0].score, 1e-4);
        assertEquals(0.375f, out[0].left, 1e-4);
        assertEquals(0.1875f, out[0].top, 1e-4);
        assertEquals(0.625f, out[0].right, 1e-4);
        assertEquals(0.3125f, out[0].bottom, 1e-4);
        // A picture that is twice as wide as high fills only the upper half.
        assertEquals(1, read(416, 208));
        assertEquals(0.375f, out[0].left, 1e-4);
        assertEquals(0.375f, out[0].top, 1e-4);
        assertEquals(0.625f, out[0].bottom, 1e-4);
    }

    @Test
    public void keepsTheSurestWhenThereAreTooMany() throws DetectorException {
        for (int i = 0; i < 10; i++) put(20 + i * 32, 100, 20, 20, 0, 1, 0.3f + i * 0.05f);
        assertEquals(4, read(416, 416));
        float least = 1;
        for (Detection d : out) least = Math.min(least, d.score);
        assertEquals(0.6f, least, 1e-4);
    }

    @Test
    public void aPersonLearnsOfTheWeakTwoWheelerBelow() throws DetectorException {
        put(200, 100, 40, 80, 0, 0.9f, 0.8f);
        put(200, 118, 36, 50, 1, 0.1f, 0.6f);
        assertEquals("the weak one is not handed on", 1, read(416, 416));
        assertSame(Kind.PERSON, out[0].kind);
        assertSame(Kind.BICYCLE, out[0].cycle);
        put(200, 118, 36, 50, 1, 0.1f, 0.4f);
        assertEquals(1, read(416, 416));
        assertNull("too weak", out[0].cycle);
        put(200, 118, 36, 50, 1, 0, 0);
        put(300, 118, 36, 50, 1, 0.1f, 0.6f);
        assertEquals(1, read(416, 416));
        assertNull("beside him", out[0].cycle);
    }

    @Test
    public void ofManyWeakOnesTheSurestCount() throws DetectorException {
        put(20, 300, 30, 60, 0, 0.9f, 0.8f);
        for (int i = 0; i < 60; i++) put(100 + i % 15 * 20, 20 + i / 15 * 32, 10, 10, 1, 0.1f, 0.6f);
        put(20, 314, 30, 40, 1, 0.15f, 0.9f);
        assertEquals(1, read(416, 416));
        assertSame(Kind.BICYCLE, out[0].cycle);
        assertEquals("a car never gets one", 2, readCar());
    }

    private int readCar() throws DetectorException {
        put(20, 250, 30, 60, 2, 0.9f, 0.7f);
        int n = read(416, 416);
        for (int i = 0; i < n; i++) if (out[i].kind != Kind.PERSON) assertNull(out[i].cycle);
        return n;
    }

    @Test
    public void weakAndDamagedAnswers() throws DetectorException {
        put(208, 104, 104, 52, 2, 0.4f, 0.4f);
        assertEquals("object and class count together", 0, read(416, 416));
        put(208, 104, 104, 52, 2, 0.9f, Float.NaN);
        assertEquals(0, read(416, 416));
        put(208, 104, 104, 52, 2, Float.NaN, 0.9f);
        assertThrows(DetectorException.class, () -> read(416, 416));
        assertThrows(DetectorException.class, () -> output.read(FloatBuffer.allocate(8), 416, 416, out));
    }
}
