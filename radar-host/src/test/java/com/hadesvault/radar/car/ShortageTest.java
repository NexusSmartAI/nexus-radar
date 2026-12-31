/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.car.Figure.Look;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.Queue;

/** A lack of memory for a picture must not end the process of Radar. */
public class ShortageTest {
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
        public void fill(Shape s, int color) {
            plain++;
        }

        @Override
        public void picture(Picture p, float left, float top, float tone, int ground, float strength) {
            copies++;
        }
    }

    /** One frame, and then the work that it has ordered. */
    private Count frame(long now, Figure... all) {
        Count p = new Count();
        figures.time(now);
        figures.begin(Coat.GRAPHITE, 24);
        for (Figure f : all) {
            figures.draw(p, f, 100, 100, 0, Look.SEEN, 1, 1);
            figures.trail(p, f, 100, 100, 0, Look.SEEN, 9);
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
        frame(0, Figure.CAR);
        assertEquals("the car and its trail", 2, frame(10, Figure.CAR).copies);
        assertTrue(figures.bytes() > 0);
        poor = true;
        frame(1000, Figure.CAR, Figure.BUS);
        int before = tries;
        Count p = frame(2000, Figure.CAR, Figure.BUS);
        assertEquals("the caches are free", 0, p.copies);
        assertEquals(0, figures.bytes());
        assertTrue("but everything is drawn", p.plain > 0);
        for (long now = 2100; now < 2000 + Shortage.PAUSE_MS; now += 100) assertTrue(frame(now, Figure.CAR, Figure.BUS).plain > 0);
        assertEquals("no try in the pause", before, tries);
        poor = false;
        frame(2000 + Shortage.PAUSE_MS, Figure.CAR, Figure.BUS);
        assertEquals(before + 4, tries);
        assertEquals(4, frame(2100 + Shortage.PAUSE_MS, Figure.CAR, Figure.BUS).copies);
    }

    @Test
    public void whileMemoryIsMissingThereIsOneTryInTenSeconds() {
        poor = true;
        for (long now = 0; now < 60_000; now += 100) assertTrue(frame(now, Figure.CAR).plain > 0);
        assertTrue("" + tries, tries <= 6 * 2);
    }

    /** The picture of the ground shares it. */
    @Test
    public void aLackForTheGroundFreesTheFiguresToo() {
        frame(0, Figure.CAR);
        frame(10, Figure.CAR);
        shortage.make(() -> {
            throw new OutOfMemoryError();
        });
        assertTrue("the painter frees the ground then", figures.time(20));
        figures.begin(Coat.GRAPHITE, 24);
        assertEquals(0, figures.bytes());
        assertEquals(0, frame(30, Figure.CAR).copies);
    }
}
