/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.Marks;
import com.hadesvault.radar.car.Figure.Look;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

/** The drawn things, and whether they can be seen in the sun and at night. */
public class FigureTest {
    /** Takes the farthest points of all parts, with the width of their lines and what is seen of a blur. */
    private static final class Size extends Quiet {
        final float[] all = {Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        /** Colours of the parts. */
        final Set<Integer> colors = new HashSet<>();
        private final Deque<float[]> pushed = new ArrayDeque<>();
        private float x, y, scale = 1, turn;

        @Override
        public void push(float x, float y, float scale, float turn) {
            assertTrue("figures are turned by quarters", turn % 90 == 0);
            pushed.push(new float[]{this.x, this.y, this.scale, this.turn});
            float[] to = at(x, y);
            this.x = to[0];
            this.y = to[1];
            this.scale *= scale;
            this.turn += turn;
        }

        @Override
        public void pop() {
            float[] p = pushed.pop();
            x = p[0];
            y = p[1];
            scale = p[2];
            turn = p[3];
        }

        private float[] at(float a, float b) {
            double r = Math.toRadians(turn);
            return new float[]{(float) (x + scale * (a * Math.cos(r) - b * Math.sin(r))), (float) (y + scale * (a * Math.sin(r) + b * Math.cos(r)))};
        }

        private void add(float l, float t, float r, float b, float more) {
            for (float[] p : new float[][]{at(l - more, t - more), at(r + more, b + more)}) {
                all[0] = Math.min(all[0], p[0]);
                all[1] = Math.min(all[1], p[1]);
                all[2] = Math.max(all[2], p[0]);
                all[3] = Math.max(all[3], p[1]);
            }
        }

        private void add(Shape s, float more) {
            float[] b = s.bounds();
            add(b[0], b[1], b[2], b[3], more);
        }

        @Override
        public void fill(Shape s, int color) {
            add(s, 0);
            colors.add(color);
        }

        @Override
        public void fill(Shape s, Fade f) {
            add(s, 0);
            for (int c : f.colors) colors.add(c);
        }

        @Override
        public void stroke(Shape s, int color, float width) {
            add(s, width / 2);
            colors.add(color);
        }

        /** Farther out less than a twentieth of it is left. */
        @Override
        public void soft(Shape s, int color, float width, float blur) {
            add(s, width / 2 + 1.65f * blur);
        }

        @Override
        public void dashes(Shape s, int color, float width, float on, float off) {
            add(s, width / 2);
            colors.add(color);
        }

        @Override
        public void circle(float a, float b, float r, int color, float width) {
            oval(a, b, r, r, color, width);
        }

        @Override
        public void oval(float a, float b, float rx, float ry, int color, float width) {
            add(a - rx, b - ry, a + rx, b + ry, width / 2);
            colors.add(color);
        }

        @Override
        public void box(float l, float t, float r, float b, float round, int color, float width) {
            add(l, t, r, b, width / 2);
            colors.add(color);
        }

        @Override
        public void symbol(int symbol, float left, float top, float size) {
            throw new AssertionError("no second sign");
        }
    }

    private static Size paint(Figure f, Coat coat, float metre, int turn, Look look) {
        Size s = new Size();
        f.paint(s, coat, metre, turn, look);
        assertTrue("every push has its pop", s.pushed.isEmpty());
        return s;
    }

    /** Its picture is as big as this, and what reaches out of it is cut off. */
    @Test
    public void aFigureStaysInsideOfItsPicture() {
        for (Figure f : Figure.values()) {
            for (Look l : Look.values()) {
                for (float metre : new float[]{20, 24, 27, 38}) {
                    for (int turn = 0; turn < (f.upright() ? 90 : 360); turn += 90) {
                        Size s = paint(f, Coat.GRAPHITE, metre, turn, l);
                        float[] room = f.room(metre, turn, l);
                        for (int i = 0; i < 4; i++) {
                            float over = i < 2 ? room[i] - s.all[i] : s.all[i] - room[i];
                            assertTrue(f + " " + l + " " + turn + " edge " + i + " by " + over + " at " + metre, over <= 0.5f);
                        }
                    }
                }
            }
        }
    }

    /** Things counts with this size when it keeps two of them apart. Who stands upright reaches up from the ground that he takes. */
    @Test
    public void theGroundOfAFigureIsAsBigAsItsOutline() {
        for (Figure f : Figure.values()) {
            float[] b = f.outline.bounds().clone();
            if (f.upright()) {
                assertTrue(f.name(), b[1] < -40 && b[3] <= f.halfLength + 4);
                continue;
            }
            assertTrue(f + " is " + b[2] + " wide", b[2] <= f.halfWidth + 1 && b[2] > f.halfWidth * 0.55f);
            assertTrue(f + " is " + b[1] + " long", Math.max(-b[1], b[3]) <= f.halfLength + 1 && -b[1] > f.halfLength * 0.8f);
        }
    }

    @Test
    public void allAreTrueToScale() {
        Object[][] sizes = {{Figure.CAR, 1.88, 4.28}, {Figure.OWN, 1.88, 4.28}, {Figure.VAN, 1.84, 4.82}, {Figure.BUS, 2.5, 10.5},
                {Figure.TRUCK, 2.28, 6.9}, {Figure.THREE_WHEELER, 1.36, 2.7}, {Figure.MOTORCYCLE, 1.1 * 1.25, 2.3 * 1.25},
                {Figure.BICYCLE, 0.9 * 1.25, 1.96 * 1.25}, {Figure.SMALL_VEHICLE, 1.3, 2.7}, {Figure.VEHICLE, 1.8, 4.3},
                {Figure.LONG_VEHICLE, 2.3, 7.0}, {Figure.LONGEST_VEHICLE, 2.5, 10.5}};
        for (Object[] o : sizes) {
            Figure f = (Figure) o[0];
            float[] b = f.outline.bounds();
            float metres = f.scale(1, Look.SEEN);
            assertEquals(f + " wide", (double) o[1], (b[2] - b[0]) * metres, 0.06);
            assertEquals(f + " long", (double) o[2], (b[3] - b[1]) * metres, 0.06);
        }
    }

    @Test
    public void everyKindHasAFigure() {
        for (Kind k : Kind.values()) assertTrue(k.name(), Figure.of(k) != Figure.MOVED && Figure.of(k) != Figure.OWN);
        assertEquals("not sure which one", Figure.SMALL_VEHICLE, Figure.of(Kind.VEHICLE_OR_CYCLE));
        assertEquals(Figure.THING, Figure.of(Kind.KERB));
        assertEquals(Figure.COW, Figure.of(Kind.HORSE));
        assertEquals(Figure.ANIMAL, Figure.of(Kind.SHEEP));
        assertTrue(Figure.of(Kind.PERSON).upright() && Figure.of(Kind.CAT).upright() && !Figure.of(Kind.BICYCLE).upright());
    }

    /** Without a sure name it must not look like a car or a bus. */
    @Test
    public void aVehicleWithoutANameIsOnlyAForm() {
        float[] along = {2.7f, 4.3f, 7, 11};
        Figure[] forms = {Figure.SMALL_VEHICLE, Figure.VEHICLE, Figure.LONG_VEHICLE, Figure.LONGEST_VEHICLE};
        for (int i = 0; i < 4; i++) {
            assertEquals(forms[i], Figure.of(Kind.VEHICLE, along[i]));
            assertEquals(forms[i], Figure.of(Kind.VEHICLE_OR_CYCLE, along[i]));
            assertEquals("a name counts more", Figure.CAR, Figure.of(Kind.CAR, along[i]));
            for (Coat c : Coat.values()) assertFalse("no windows", paint(forms[i], c, 24, 0, Look.SEEN).colors.contains(c.others.glass));
        }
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
        int plate = over(Palette.PLATE, 0xFFFFFFFF);
        for (int ground : new int[]{Palette.GROUND, 0xFF000000 | Palette.PLATE}) {
            assertTrue(contrast(Palette.TEXT, ground) >= 7);
            assertTrue(contrast(Palette.DIM, ground) >= 7);
            for (AlertLevel l : AlertLevel.values()) assertTrue(l.name(), contrast(Marks.color(l), ground) >= 4.5);
        }
        assertTrue("the plate of a word over the brightest thing", contrast(Palette.TEXT, plate) >= 4.5);
        int light = over(Palette.NEAR, Palette.GROUND);
        for (int color : new int[]{Palette.BODY, Palette.PEOPLE, Palette.OWN, Palette.COAT}) {
            assertTrue("on the ground", contrast(color, Palette.GROUND) >= 7);
            assertTrue("in the light of a watched side", contrast(color, light) >= 3);
        }
        assertTrue("edge of a side that is not watched", contrast(Palette.OFF, Palette.GROUND) >= 4.5);
        assertTrue("a watched side is brighter than the ground", contrast(light, Palette.GROUND) >= 2);
    }

    private static float[] hsv(int c) {
        int r = c >> 16 & 255;
        int g = c >> 8 & 255;
        int b = c & 255;
        float most = Math.max(r, Math.max(g, b));
        return new float[]{r, g, b, most == 0 ? 0 : (most - Math.min(r, Math.min(g, b))) / most};
    }

    /** Amber and red mean an alert, and nothing else; nothing is green. */
    @Test
    public void onlyAnAlertHasAColour() {
        for (Coat coat : Coat.values()) {
            for (Figure f : Figure.values()) {
                for (int c : paint(f, coat, 24, 0, Look.SEEN).colors) {
                    float[] v = hsv(c);
                    // The rear lamps of the own car are a dark red.
                    boolean lamp = f == Figure.OWN && (c & 0xFFFFFF) == 0x8E4A4C;
                    assertTrue(f + " " + coat + " " + Integer.toHexString(c), lamp || v[3] < 0.35f || Math.max(v[0], Math.max(v[1], v[2])) < 0x50);
                }
                for (Look l : new Look[]{Look.WARNING, Look.DANGER}) {
                    boolean seen = false;
                    for (int c : paint(f, coat, 24, 0, l).colors) {
                        float[] v = hsv(c);
                        seen |= v[3] > 0.5f && v[0] > 200;
                        assertTrue("no green", v[3] < 0.35f || v[1] <= v[0]);
                    }
                    assertTrue(f + " " + l, seen);
                }
            }
        }
    }

    @Test
    public void theOwnCarIsTheOnlyWhiteOne() {
        for (Coat c : Coat.values()) {
            assertTrue(contrast(Coat.OWN.upper, c.others.upper) >= 1.4);
            assertTrue(contrast(Coat.OWN.upper, c.ground) >= 14);
        }
    }

    /** Own lane, next lane, farther, and farther during an alert: each paler than the one before, but still easy to see. */
    @Test
    public void aCalmFigureCanStillBeSeen() {
        for (Coat c : Coat.values()) {
            double before = 99;
            for (float tone : new float[]{0.9f, 0.76f, 0.62f, 0.62f * 0.72f}) {
                double now = contrast(Coat.mix(c.ground, c.others.upper, tone), c.ground);
                assertTrue(c + " " + tone + ": " + now, now < before && now >= (tone > 0.6f ? 4 : 2.4));
                before = now;
            }
            assertEquals(c.others.upper, Coat.mix(c.ground, c.others.upper, 1));
            assertEquals(c.ground, Coat.mix(c.ground, c.others.upper, 0));
        }
    }

    /** In a copy without colours an alert is still brighter than all others, and it has a dark and a light line. */
    @Test
    public void anAlertCanBeToldWithoutColours() {
        for (Coat c : Coat.values()) {
            int dimmed = Coat.mix(c.ground, c.others.upper, 0.9f * 0.72f);
            assertTrue(contrast(Coat.AMBER.upper, dimmed) >= 1.7);
            assertTrue(contrast(Coat.RED.shine, dimmed) >= 1.7);
            for (Look l : new Look[]{Look.WARNING, Look.DANGER}) assertTrue(paint(Figure.CAR, c, 24, 0, l).colors.contains(Coat.INK));
        }
    }

    @Test
    public void anExpectedThingIsOnlyAnOutline() {
        for (Figure f : Figure.values()) {
            for (int c : paint(f, Coat.GRAPHITE, 24, 0, Look.EXPECTED).colors) {
                assertEquals(f.name(), Coat.GRAPHITE.light & 0xFFFFFF, c & 0xFFFFFF);
                assertTrue("paler than one that is seen", c >>> 24 < 170);
            }
        }
    }

    @Test
    public void theThemeIsFoundByItsName() {
        assertEquals(Coat.TEAL, Coat.of("TEAL"));
        assertEquals(Coat.GRAPHITE, Coat.of(null));
        assertEquals(Coat.GRAPHITE, Coat.of("a new one"));
    }
}
