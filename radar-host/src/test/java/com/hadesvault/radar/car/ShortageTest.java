/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.Queue;

/** A lack of memory for a picture must not end the process of Radar. */
public class ShortageTest {
    private static final Stage STAGE = new Stage(520, 392, 18, true, Stage.Scale.DRIVE);
    private final Shortage shortage = new Shortage();
    private final Queue<Runnable> work = new ArrayDeque<>();
    private boolean poor;
    private int tries;
    private final Figures figures = new Figures((w, h, d) -> {
        tries++;
        if (poor) throw new OutOfMemoryError();
        return SvgPen.make(w, h, d);
    }, work::add, () -> { }, shortage);

    private static final class Count extends Quiet {
        int copies;
        int plain;

        @Override
        public void area(float[] corners, int color, float width) {
            plain++;
        }

        @Override
        public void picture(Picture p, float left, float top, float tone, int ground, float strength) {
            copies++;
        }
    }

    /** One frame, and then the work that it has ordered. */
    private Count frame(long now, Form... all) {
        Count p = new Count();
        figures.time(now);
        figures.begin(Palette.GRAPHITE, STAGE);
        for (Form f : all) {
            figures.vehicle(p, f, 3.2f, 6, f.wide, f.along, 0, 0, Figures.SEEN, false, false, 1, 1);
            figures.vehicle(p, f, -3.2f, 6, f.wide, f.along, 0, 0, Figures.SEEN, false, false, 1, 1);
        }
        while (!work.isEmpty()) work.remove().run();
        return p;
    }

    @Test
    public void aMakerThatThrowsGivesNullAndAPause() {
        assertEquals("picture", shortage.make(() -> "picture"));
        assertFalse(shortage.begins(0));
        assertFalse(shortage.lasts(0));
        assertNull(shortage.make(() -> {
            throw new OutOfMemoryError();
        }));
        assertTrue("at once, before anybody has asked", shortage.lasts(500));
        assertTrue(shortage.begins(500));
        assertFalse("the caches are freed only once", shortage.begins(600));
        assertTrue(shortage.lasts(500 + Shortage.PAUSE_MS - 1));
        assertFalse(shortage.lasts(500 + Shortage.PAUSE_MS));
    }

    /** Only a lack of memory is expected here. */
    @Test(expected = IllegalStateException.class)
    public void anotherFaultIsNotHidden() {
        shortage.make(() -> {
            throw new IllegalStateException();
        });
    }

    @Test
    public void figuresArePlainUntilThereIsMemoryAgain() {
        frame(0, Form.CAR);
        assertEquals("one at each side", 2, frame(10, Form.CAR).copies);
        assertTrue(figures.bytes() > 0);
        poor = true;
        frame(1000, Form.CAR, Form.LONG);
        int before = tries;
        Count p = frame(2000, Form.CAR, Form.LONG);
        assertEquals("the caches are free", 0, p.copies);
        assertEquals(0, figures.bytes());
        assertTrue("but everything is drawn", p.plain > 0);
        for (long now = 2100; now < 2000 + Shortage.PAUSE_MS; now += 100) assertTrue(frame(now, Form.CAR, Form.LONG).plain > 0);
        assertEquals("no try in the pause", before, tries);
        poor = false;
        frame(2000 + Shortage.PAUSE_MS, Form.CAR, Form.LONG);
        assertEquals(before + 4, tries);
        assertEquals(4, frame(2100 + Shortage.PAUSE_MS, Form.CAR, Form.LONG).copies);
    }

    @Test
    public void whileMemoryIsMissingThereIsOneTryInTenSeconds() {
        poor = true;
        for (long now = 0; now < 60_000; now += 100) assertTrue(frame(now, Form.CAR).plain > 0);
        assertTrue("" + tries, tries <= 6 * 2);
    }

    /** The picture of the ground shares it. */
    @Test
    public void aLackForTheGroundFreesTheFiguresToo() {
        frame(0, Form.CAR);
        frame(10, Form.CAR);
        shortage.make(() -> {
            throw new OutOfMemoryError();
        });
        assertTrue("the painter frees the ground then", figures.time(20));
        figures.begin(Palette.GRAPHITE, STAGE);
        assertEquals(0, figures.bytes());
        assertEquals(0, frame(30, Form.CAR).copies);
    }
}
