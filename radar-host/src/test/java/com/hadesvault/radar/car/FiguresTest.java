/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

/** The pictures of the vehicles: made once for each step of the road, never waited for, and never too many. */
public class FiguresTest {
    private static final Stage HOME = new Stage(720, 488, 18, true, Stage.Scale.DRIVE), BACK = new Stage(720, 488, 18, true, Stage.Scale.BACK);
    private static final Form[] VEHICLES = {Form.TWO, Form.THREE, Form.CAR, Form.LONG};
    private final Queue<Runnable> work = new ArrayDeque<>();
    private int made;
    private int asked;
    private final Figures figures = new Figures(this::make, work::add, () -> asked++);

    private Picture make(int width, int height, Figures.Drawing drawing) {
        made++;
        return SvgPen.make(width, height, drawing);
    }

    private void work() {
        while (!work.isEmpty()) work.remove().run();
    }

    /** Counts what is copied and what is drawn part by part. */
    private static final class Count extends Quiet {
        final List<Picture> copies = new ArrayList<>();
        final List<Integer> plain = new ArrayList<>();
        float[] pull;

        @Override
        public void area(float[] corners, int color, float width) {
            plain.add(color);
        }

        @Override
        public void pulled(Picture p, float[] m, float tone, int ground, float strength) {
            copies.add(p);
            pull = m.clone();
        }
    }

    private Count draw(Palette look, Stage s, Form f, float x, float y, int turn, int level, int how) {
        Count p = new Count();
        figures.begin(look, s);
        figures.vehicle(p, f, x, y, f.wide, f.along, turn, level, how, false, false, 1, 1);
        return p;
    }

    @Test
    public void aVehicleNeverWaitsForItsPicture() {
        int all = 0;
        for (Form f : VEHICLES) {
            for (int level = 0; level < 3; level++) {
                Count first = draw(Palette.GRAPHITE, HOME, f, 3, 6, 0, level, Figures.SEEN);
                assertTrue(f + " " + level, first.copies.isEmpty() && !first.plain.isEmpty());
                if (level > 0) {
                    int c = Palette.alert(level == 2 ? com.hadesvault.radar.core.feature.AlertLevel.DANGER
                            : com.hadesvault.radar.core.feature.AlertLevel.WARNING)[1];
                    assertTrue("in the colour of the alert", first.plain.contains(c));
                }
                all++;
            }
            draw(Palette.GRAPHITE, HOME, f, 3, 6, 0, 0, Figures.EXPECTED);
            draw(Palette.GRAPHITE, HOME, f, 3, 6, 0, 0, Figures.LOST);
            all += 2;
        }
        assertEquals("asked for once each", all, work.size());
        work();
        assertEquals(all, made);
        assertEquals("a new frame for each", all, asked);
        Count second = draw(Palette.GRAPHITE, HOME, Form.LONG, 3, 6, 0, 1, Figures.SEEN);
        assertTrue(second.copies.size() == 1 && second.plain.isEmpty() && work.isEmpty());
    }

    /** One that drives by needs a picture for each step only, and in between the nearest one is pulled to its place. */
    @Test
    public void eachStepIsMadeOnlyOnce() {
        for (int round = 0; round < 3; round++) {
            for (float y = -8; y <= 12; y += 0.1f) {
                Count p = draw(Palette.GRAPHITE, HOME, Form.CAR, 3, y, 0, 0, Figures.SEEN);
                if (round > 0) assertEquals(1, p.copies.size());
                work();
            }
        }
        // Eleven steps of two metres, and what is farther away is quieter in three steps.
        assertTrue("" + made, made <= 11 + 2 * 3);
        int before = made;
        draw(Palette.TEAL, HOME, Form.CAR, 3, 4, 0, 0, Figures.SEEN);
        work();
        draw(Palette.TEAL, HOME, Form.CAR, 3, 4, 180, 0, Figures.SEEN);
        work();
        draw(Palette.TEAL, BACK, Form.CAR, 3, 4, 180, 0, Figures.SEEN);
        work();
        assertEquals("another theme, turn and view", before + 3, made);
    }

    /** One that drives away gets quieter, one that is known better gets longer: no plain form flashes up in between. */
    @Test
    public void anotherShadeOrLengthStandsInUntilItsOwnIsMade() {
        draw(Palette.GRAPHITE, HOME, Form.CAR, 3, 4, 0, 0, Figures.SEEN);
        work();
        for (float y = 4; y <= 14; y += 0.1f) {
            Count p = draw(Palette.GRAPHITE, HOME, Form.CAR, 3, y, 0, 0, Figures.SEEN);
            assertTrue("at " + y, p.copies.size() == 1 && p.plain.isEmpty());
            if (Math.round(y * 10) % 20 == 0) work();
        }
        bus(6, false);
        work();
        for (float along = 6; along <= 12; along += 0.3f) {
            Count p = bus(along, along > 9);
            assertTrue("long " + along, p.copies.size() == 1 && p.plain.isEmpty());
        }
        Count alert = draw(Palette.GRAPHITE, HOME, Form.CAR, 3, 4, 0, 2, Figures.SEEN);
        assertTrue("but never one without the colour of the alert", alert.copies.isEmpty() && !alert.plain.isEmpty());
    }

    private Count bus(float along, boolean open) {
        Count p = new Count();
        figures.begin(Palette.GRAPHITE, HOME);
        figures.vehicle(p, Form.LONG, 3, 6, 2.5f, along, 0, 0, Figures.SEEN, false, open, 1, 1);
        return p;
    }

    /** The feet of a vehicle stand exactly where it is, not where its picture was made. */
    @Test
    public void aPictureIsPulledToItsPlace() {
        draw(Palette.GRAPHITE, HOME, Form.CAR, 3, 6, 0, 0, Figures.SEEN);
        work();
        float[] before = null;
        for (float x = 2.6f; x < 3.4f; x += 0.05f) {
            Count p = draw(Palette.GRAPHITE, HOME, Form.CAR, x, 6, 0, 0, Figures.SEEN);
            assertEquals(1, p.copies.size());
            if (before != null) assertEquals("so far as the road says", HOME.eye.x(x, 3.8f, 0) - HOME.eye.x(x - 0.05f, 3.8f, 0), at(p.pull) - at(before), 0.3f);
            before = p.pull;
        }
    }

    /** A point near the feet, pulled. */
    private static float at(float[] m) {
        return m[0] * 50 + m[2] * 100 + m[4];
    }

    @Test
    public void theSumOfTheMemoryIsRight() {
        draw(Palette.GRAPHITE, HOME, Form.CAR, 3, 6, 0, 0, Figures.SEEN);
        work();
        Picture car = draw(Palette.GRAPHITE, HOME, Form.CAR, 3, 6, 0, 0, Figures.SEEN).copies.get(0);
        assertEquals(car.bytes(), figures.bytes());
        // One that is finished only after its view was forgotten does not count.
        draw(Palette.GRAPHITE, HOME, Form.LONG, 3, 6, 0, 0, Figures.SEEN);
        draw(Palette.DUSK, BACK, Form.CAR, 3, 6, 0, 0, Figures.SEEN);
        work();
        assertEquals(draw(Palette.DUSK, BACK, Form.CAR, 3, 6, 0, 0, Figures.SEEN).copies.get(0).bytes(), figures.bytes());
        figures.rest();
        assertEquals(0, figures.bytes());
        figures.begin(Palette.DUSK, BACK);
        assertEquals("nothing of it comes back", 0, figures.bytes());
    }

    @Test
    public void thereIsALimit() {
        Stage full = new Stage(1280, 720, 18, true, Stage.Scale.DRIVE);
        int most = 0;
        for (int level = 0; level < 3; level++) {
            for (Form f : VEHICLES) {
                for (float x = -5; x <= 5; x += 2.5f) {
                    for (float y = -8; y <= 14; y += 2) {
                        draw(Palette.GRAPHITE, full, f, x, y, 0, level, Figures.SEEN);
                        work();
                        figures.begin(Palette.GRAPHITE, full);
                        assertTrue(figures.bytes() <= Figures.MOST_BYTES);
                        most = Math.max(most, figures.bytes());
                    }
                }
            }
        }
        assertTrue("and it is used", most > Figures.MOST_BYTES / 2);
        assertEquals("what was drawn just now is still there", 1, draw(Palette.GRAPHITE, full, Form.LONG, 5, 14, 0, 2, Figures.SEEN).copies.size());
    }

    @Test
    public void withoutMemoryItStaysAPlainForm() {
        int[] tries = {0};
        Figures poor = new Figures((w, h, d) -> {
            tries[0]++;
            return null;
        }, Runnable::run, () -> asked++);
        for (int i = 0; i < 5; i++) {
            Count p = new Count();
            poor.begin(Palette.GRAPHITE, HOME);
            poor.vehicle(p, Form.CAR, 3, 6, 1.8f, 4.4f, 0, 0, Figures.SEEN, false, false, 1, 1);
            assertTrue(p.copies.isEmpty() && !p.plain.isEmpty());
        }
        assertEquals("not tried again and again", 1, tries[0]);
        assertEquals("and no frame is asked for", 0, asked);
    }

    /** Nobody must overlook a two-wheeler, however far away it is. */
    @Test
    public void aTwoWheelerIsNeverTiny() {
        for (float y = -8; y < 14; y += 1) {
            float wide = Form.TWO.wide * Figures.bigger(HOME, Form.TWO, y, Form.TWO.wide) * HOME.eye.metre(y);
            assertTrue(y + ": " + wide, wide >= 23.9f);
        }
        assertEquals("all others are true to size", 1, Figures.bigger(HOME, Form.CAR, 14, 1.8f), 0);
    }

    /** Amber and red wait ready beside each near vehicle, but not for every step of it. */
    @Test
    public void whatIsPreparedServesTheStepsAroundItToo() {
        for (float y = -8; y <= 12; y += 0.1f) {
            figures.begin(Palette.GRAPHITE, HOME);
            for (int level = 1; level <= 2; level++) figures.prepare(Form.CAR, 3, y, 1.8f, 4.4f, 0, level, Figures.SEEN, false, false);
            work();
        }
        assertTrue("" + made, made <= 2 * 5);
        int before = made;
        for (float y = 12; y >= 0; y -= 0.1f) {
            Count p = draw(Palette.GRAPHITE, HOME, Form.CAR, 3, y, 0, 2, Figures.SEEN);
            assertTrue("an alert begins with a picture, not with the plain form", p.plain.isEmpty() && p.copies.size() == 1);
            work.clear();
            figures.rest();
            figures.begin(Palette.GRAPHITE, HOME);
            figures.prepare(Form.CAR, 3, y, 1.8f, 4.4f, 0, 2, Figures.SEEN, false, false);
            work();
        }
        assertTrue(made > before);
    }
}
