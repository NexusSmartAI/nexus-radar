/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.Marks;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;

import org.junit.Test;

/** The drawn things, and whether they can be seen in the sun and at night. */
public class FigureTest {
    /** Takes the farthest point of all parts, with the width of the lines. */
    private static final class Size implements Pen, Outline {
        float x;
        float y;
        private float more;

        private void read(Shape s, float width) {
            more = width / 2;
            Outline.read(s.path, this);
        }

        @Override
        public void fill(Shape s, int color) {
            read(s, 0);
        }

        @Override
        public void stroke(Shape s, int color, float width) {
            read(s, width);
        }

        @Override
        public void move(float a, float b) {
            x = Math.max(x, Math.abs(a) + more);
            y = Math.max(y, Math.abs(b) + more);
        }

        @Override
        public void line(float a, float b) {
            move(a, b);
        }

        @Override
        public void curve(float x1, float y1, float x2, float y2, float a, float b) {
            move(a, b);
        }

        @Override
        public void close() {
        }

        @Override
        public void push(float a, float b, float scale, float turn) {
            throw new AssertionError("a figure does not know where it stands");
        }

        @Override
        public void pop() {
            throw new AssertionError();
        }

        @Override
        public void circle(float a, float b, float r, int color, float width) {
            throw new AssertionError();
        }

        @Override
        public void box(float l, float t, float r, float b, float round, int color, float width) {
            throw new AssertionError("no frame around a figure");
        }

        @Override
        public void area(float[] corners, int color, float width) {
            throw new AssertionError();
        }

        @Override
        public void glow(float[] corners, float a, float b, float radius, int near, int far) {
            throw new AssertionError();
        }

        @Override
        public void hatch(float[] corners, float gap, int color, float width) {
            throw new AssertionError();
        }

        @Override
        public void lane(float a, float top, float bottom, int color, float width) {
            throw new AssertionError();
        }

        @Override
        public void text(String s, float left, float middle, float size, int color) {
            throw new AssertionError();
        }

        @Override
        public float textWidth(String s, float size) {
            throw new AssertionError();
        }

        @Override
        public void symbol(int symbol, float left, float top, float size) {
            throw new AssertionError("no second sign");
        }
    }

    /** Things counts with this size when it keeps two of them apart. */
    @Test
    public void aFigureStaysInsideOfItsSize() {
        for (Figure f : Figure.values()) {
            for (AlertLevel l : AlertLevel.values()) {
                Size s = new Size();
                f.draw(s, l, f.scale);
                assertTrue(f + " is " + s.x + " wide", s.x * f.scale <= f.halfWidth * f.scale + Things.PAD + 4);
                assertTrue(f + " is " + s.y + " long", s.y * f.scale <= f.halfLength * f.scale + Things.PAD + 4);
                assertTrue(f + " is not much smaller either", s.x > f.halfWidth * 0.8f && s.y > f.halfLength * 0.8f);
            }
        }
    }

    @Test
    public void everyKindHasAFigure() {
        for (Kind k : Kind.values()) {
            assertTrue(k.name(), Figure.of(k) != Figure.MOVED);
            assertTrue(Figure.size(k) > 0.5f && Figure.size(k) < 1.5f);
        }
        assertEquals("not sure which one", Figure.VEHICLE, Figure.of(Kind.VEHICLE_OR_CYCLE));
        assertEquals(Figure.THING, Figure.of(Kind.KERB));
        assertEquals(Figure.ANIMAL, Figure.of(Kind.COW));
    }

    @Test
    public void aWorseAlertHasAWiderOutline() {
        float before = -1;
        for (AlertLevel l : AlertLevel.values()) {
            assertTrue(l.name(), Figure.outline(l) > before);
            before = Figure.outline(l);
        }
    }

    // --- Colours

    private static double light(int color) {
        double sum = 0;
        double[] part = {0.2126, 0.7152, 0.0722};
        for (int i = 0; i < 3; i++) {
            double c = (color >> 16 - 8 * i & 255) / 255.0;
            sum += part[i] * (c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4));
        }
        return sum;
    }

    static double contrast(int a, int b) {
        double x = light(a);
        double y = light(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    /** A colour that lets some of the ground through. */
    private static int over(int color, int ground) {
        double part = (color >>> 24) / 255.0;
        int out = 0xFF;
        for (int shift = 16; shift >= 0; shift -= 8) {
            out = out << 8 | (int) Math.round((color >> shift & 255) * part + (ground >> shift & 255) * (1 - part));
        }
        return out;
    }

    @Test
    public void wordsAndMarksHaveEnoughContrast() {
        int plate = over(CarDrawing.PLATE, 0xFFFFFFFF);
        for (int ground : new int[]{CarDrawing.GROUND, 0xFF000000 | CarDrawing.PLATE}) {
            assertTrue(contrast(CarDrawing.TEXT, ground) >= 7);
            assertTrue(contrast(CarDrawing.DIM, ground) >= 7);
            for (AlertLevel l : AlertLevel.values()) assertTrue(l.name(), contrast(Marks.color(l), ground) >= 4.5);
        }
        assertTrue("the plate of a word over the brightest thing", contrast(CarDrawing.TEXT, plate) >= 4.5);
        int light = over(CarDrawing.NEAR, CarDrawing.GROUND);
        for (int color : new int[]{Figure.BODY, Figure.PEOPLE, CarDrawing.OWN, Figure.COAT}) {
            assertTrue("on the ground", contrast(color, CarDrawing.GROUND) >= 7);
            assertTrue("in the light of a watched side", contrast(color, light) >= 3);
        }
        assertTrue("edge of a side that is not watched", contrast(CarDrawing.OFF, CarDrawing.GROUND) >= 4.5);
        assertTrue("a watched side is brighter than the ground", contrast(light, CarDrawing.GROUND) >= 2);
    }

    /** Cream against blue-grey: the others are darker, and only the own car is warm. */
    @Test
    public void theOwnCarLooksDifferentFromAllOthers() {
        assertTrue(contrast(CarDrawing.OWN, Figure.BODY) >= 1.4);
        assertTrue((CarDrawing.OWN >> 16 & 255) > (CarDrawing.OWN & 255));
        assertTrue((Figure.BODY >> 16 & 255) < (Figure.BODY & 255));
    }

    /** With places in metres: calmer than in the own lane, but still easy to see, also when it fades. */
    @Test
    public void aCalmFigureCanStillBeSeen() {
        int road = over(0x4A4F6E8A, CarDrawing.ROAD);
        assertTrue("the own lane stands out", contrast(CarDrawing.ROAD, CarDrawing.GROUND) >= 1.6);
        for (int color : new int[]{Figure.BODY, Figure.PEOPLE, Figure.COAT}) {
            assertTrue("in the own lane", contrast(color, road) >= 4);
            assertTrue("in the next lane", contrast(Figure.mix(CarDrawing.GROUND, color, 0.74f), CarDrawing.GROUND) >= 5);
            assertTrue("far aside", contrast(Figure.mix(CarDrawing.GROUND, color, 0.58f), CarDrawing.GROUND) >= 3);
        }
        assertEquals(Figure.BODY, Figure.mix(CarDrawing.GROUND, Figure.BODY, 1));
        assertEquals(CarDrawing.GROUND, Figure.mix(CarDrawing.GROUND, Figure.BODY, 0));
    }

    @Test
    public void aSoftFigureIsNotBigger() {
        for (Figure f : Figure.values()) {
            Size sharp = new Size();
            Size soft = new Size();
            f.draw(sharp, AlertLevel.NONE, f.scale);
            f.draw(soft, AlertLevel.NONE, f.scale, 0.7f, true);
            assertEquals(sharp.x, soft.x, 0.01);
            assertEquals(sharp.y, soft.y, 0.01);
        }
    }
}
