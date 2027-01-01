/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.core.around.Lane;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashSet;
import java.util.Queue;
import java.util.Set;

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

    /** Of the whole drawing: what is copied, and the colours and texts of what is drawn without a picture. */
    private static final class Seen extends Quiet {
        final Set<Integer> colors = new HashSet<>();
        final StringBuilder texts = new StringBuilder();
        int copies, circles;

        @Override
        public void picture(Picture p, float left, float top, float tone, int ground, float strength) {
            copies++;
        }

        @Override
        public void area(float[] corners, int color, float width) {
            colors.add(color);
            // The round edge of a sign.
            if (corners.length > 60) circles++;
        }

        @Override
        public void area(float[] corners, Fade f, float width) {
            for (int c : f.colors) colors.add(c);
        }

        @Override
        public void text(String s, float left, float middle, float size, int color) {
            texts.append(s).append(' ');
        }

        @Override
        public float textWidth(String s, float size) {
            return s.length() * size * 0.5f;
        }
    }

    /** A person in danger, the own car, the light and the plate stay, and become pictures again. */
    @Test
    public void thePersonOfAnAlertIsSeenWithoutMemoryToo() {
        Metres m = new Metres();
        m.mark(Place.FRONT, m.add(Kind.PERSON, 0.2, 3.9, Lane.OWN), 5, AlertLevel.DANGER);
        CarState state = m.state(Cars.alert(AlertLevel.DANGER, "Danger: Person, front", "Person, front"), CarState.Drive.UNKNOWN);
        for (int[] z : new int[][]{{720, 488}, {360, 240}}) {
            Shortage shortage = new Shortage();
            boolean[] none = {false};
            int[] tried = {0};
            Figures figures = new Figures((w, h, d) -> {
                tried[0]++;
                if (none[0]) throw new OutOfMemoryError();
                return SvgPen.make(w, h, d);
            }, Runnable::run, () -> { }, shortage);
            Stage stage = new Stage(z[0], z[1], 18, true, Stage.Scale.DRIVE);
            CarDrawing drawing = new CarDrawing(CarDrawingTest.TEXTS, figures);
            Placed things = new Placed();
            Ring ring = new Ring();
            int usual = 0;
            for (long now = 0; now <= 30_000; now += 500) {
                none[0] = now >= 3000 && now < 4000;
                if (now == 3000) shortage.make(() -> {
                    throw new OutOfMemoryError();
                });
                int before = tried[0];
                figures.time(now);
                things.update(state, stage, now);
                ring.update(state, now);
                Seen p = new Seen();
                drawing.live(p, stage, state, things, ring);
                String at = z[0] + " at " + now;
                assertTrue(at, p.texts.toString().contains("Person"));
                if (now == 2500) usual = p.copies;
                if (now >= 3000 && now < 13_000) {
                    assertEquals(at, 0, p.copies);
                    assertEquals("no try in the pause", before, tried[0]);
                    int[] red = Palette.alert(AlertLevel.DANGER);
                    assertTrue("the sign, " + at, p.circles > 0 && p.colors.contains(red[0]));
                    if (stage.column) assertTrue("the plate, " + at, p.colors.contains(Palette.mix(red[0], red[1], 0.85f)));
                    assertTrue("the own car, " + at, p.colors.size() > 15);
                }
                if (now >= 13_500) assertEquals(at, usual, p.copies);
            }
            assertTrue(usual > 8);
        }
    }

    /** It can also begin with one of the small parts, in the middle of a frame. */
    @Test
    public void aSmallPartWithoutMemoryIsTriedOnceAndDrawnPlain() {
        poor = true;
        figures.time(0);
        figures.begin(Palette.GRAPHITE, STAGE);
        Seen p = new Seen();
        for (int part = 1; part < 9; part++) {
            figures.put(p, figures.make(part, 0, 0, 9, 9, q -> q.area(new float[8], 0xFF112233, 0)), 0.5f);
        }
        assertEquals(1, tries);
        assertEquals("as pale as its picture would be", new HashSet<>(Collections.singletonList(Palette.part(0xFF112233, 0.5f))), p.colors);
        assertTrue("and then all is freed", figures.time(40));
    }
}
