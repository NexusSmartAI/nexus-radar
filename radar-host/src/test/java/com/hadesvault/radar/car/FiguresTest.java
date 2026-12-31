/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.car.Figure.Look;
import com.hadesvault.radar.core.detect.Kind;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.concurrent.Executor;

/** The pictures of the figures: made once, never waited for, and never too many. Also writes one page with all of them. */
public class FiguresTest {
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

        @Override
        public void fill(Shape s, int color) {
            plain.add(color);
        }

        @Override
        public void stroke(Shape s, int color, float width) {
            plain.add(color);
        }

        @Override
        public void picture(Picture p, float left, float top, float tone, int ground, float strength) {
            assertEquals("whole pixels", left, Math.round(left), 0);
            assertEquals("whole pixels", top, Math.round(top), 0);
            copies.add(p);
        }
    }

    private Count draw(Coat coat, float metre, Figure f, Look look, int turn) {
        Count p = new Count();
        figures.begin(coat, metre);
        figures.draw(p, f, 100.4f, 100.6f, turn, look, 0.76f, 1);
        return p;
    }

    @Test
    public void aFigureNeverWaitsForItsPicture() {
        for (Figure f : Figure.values()) {
            for (Look l : Look.values()) {
                Count first = draw(Coat.GRAPHITE, 24, f, l, 0);
                assertTrue(f + " " + l, first.copies.isEmpty() && !first.plain.isEmpty());
                if (l.alert()) assertTrue("in the colour of the alert", first.plain.contains(l.color | 0xFF000000));
            }
        }
        int all = Figure.values().length * Look.values().length;
        assertEquals("asked for once each", all, work.size());
        work();
        assertEquals(all, made);
        assertEquals("a new frame for each", all, asked);
        Count second = draw(Coat.GRAPHITE, 24, Figure.BUS, Look.WARNING, 0);
        assertTrue(second.copies.size() == 1 && second.plain.isEmpty() && work.isEmpty());
    }

    @Test
    public void eachIsMadeOnlyOnceForItsScaleThemeAndTurn() {
        for (int i = 0; i < 3; i++) {
            for (float metre : new float[]{24, 20, 27}) {
                draw(Coat.GRAPHITE, metre, Figure.CAR, Look.SEEN, 0);
                work();
            }
        }
        assertEquals("the three scales of the home screen are kept", 3, made);
        draw(Coat.TEAL, 27, Figure.CAR, Look.SEEN, 0);
        draw(Coat.TEAL, 27, Figure.CAR, Look.SEEN, 180);
        draw(Coat.TEAL, 27, Figure.CAR, Look.SEEN, 540);
        work();
        assertEquals(5, made);
        draw(Coat.TEAL, 27, Figure.PERSON, Look.SEEN, 0);
        draw(Coat.TEAL, 27, Figure.PERSON, Look.SEEN, 270);
        work();
        assertEquals("who stands upright is never turned", 6, made);
    }

    @Test
    public void theSumOfTheMemoryIsRight() {
        draw(Coat.GRAPHITE, 24, Figure.CAR, Look.SEEN, 0);
        work();
        Picture car = draw(Coat.GRAPHITE, 24, Figure.CAR, Look.SEEN, 0).copies.get(0);
        assertEquals(car.bytes(), figures.bytes());
        // One that is finished only after its scale was forgotten does not count.
        draw(Coat.GRAPHITE, 25, Figure.BUS, Look.SEEN, 0);
        for (int i = 0; i < 3; i++) draw(Coat.DUSK, 30 + i, Figure.CAR, Look.SEEN, 0);
        work();
        figures.begin(Coat.DUSK, 32);
        int three = 0;
        for (float metre : new float[]{30, 31, 32}) three += draw(Coat.DUSK, metre, Figure.CAR, Look.SEEN, 0).copies.get(0).bytes();
        assertEquals(three, figures.bytes());
        figures.rest();
        assertEquals(0, figures.bytes());
        figures.begin(Coat.DUSK, 32);
        assertEquals("nothing of it comes back", 0, figures.bytes());
    }

    @Test
    public void thereIsALimit() {
        for (int turn = 0; turn < 360; turn += 90) {
            for (Figure f : Figure.values()) {
                for (Look l : Look.values()) {
                    draw(Coat.GRAPHITE, 38, f, l, turn);
                    work();
                    assertTrue(figures.bytes() <= Figures.MOST_BYTES);
                }
            }
        }
        assertTrue("and it is used", figures.bytes() > Figures.MOST_BYTES / 2);
        assertEquals("what was drawn just now is still there", 1, draw(Coat.GRAPHITE, 38, Figure.MOVED, Look.DANGER, 270).copies.size());
    }

    @Test
    public void aTrailIsAsLongAsItMovesInHalfASecond() {
        figures.begin(Coat.GRAPHITE, 24);
        Count p = new Count();
        for (float speed : new float[]{0, 0.4f, 1, 1.1f, 4, 9, 30}) figures.trail(p, Figure.CAR, 0, 0, 0, Look.SEEN, speed);
        assertTrue("nothing waits for it", p.copies.isEmpty() && p.plain.isEmpty());
        work();
        assertEquals("only steps, and at most two metres", 2, made);
        figures.trail(p, Figure.CAR, 0, 0, 180, Look.SEEN, 9);
        figures.trail(p, Figure.CAR, 0, 0, 0, Look.SEEN, 1);
        assertTrue(p.copies.get(0).bytes() > 3 * p.copies.get(1).bytes());
        figures.trail(p, Figure.CAR, 0, 0, 0, Look.DANGER, 9);
        assertEquals("another colour", 1, work.size());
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
            poor.begin(Coat.GRAPHITE, 24);
            poor.draw(p, Figure.CAR, 0, 0, 0, Look.SEEN, 1, 1);
            assertTrue(p.copies.isEmpty() && !p.plain.isEmpty());
        }
        assertEquals("not tried again and again", 1, tries[0]);
        assertEquals("and no frame is asked for", 0, asked);
    }

    /** As in the plan: what a road can need at one time. */
    @Test
    public void theFiguresOfAScreenAreSmall() {
        for (float metre : new float[]{20, 24, 27, 38}) {
            figures.rest();
            for (Figure f : Figure.values()) {
                if (f != Figure.TRAIN && f != Figure.ELEPHANT && f != Figure.MOVED) draw(Coat.GRAPHITE, metre, f, Look.SEEN, 0);
            }
            work();
            figures.begin(Coat.GRAPHITE, metre);
            System.out.println("All figures with " + metre + " pixels a metre: " + figures.bytes() / 1024 + " kB");
            assertTrue(metre + ": " + figures.bytes(), figures.bytes() < (metre > 30 ? 2_000_000 : 1_350_000));
        }
    }

    // --- The page

    private static final int LIGHT = Coat.GRAPHITE.light, S = 39;

    private static void word(Pen p, String s, float x, float y) {
        p.text(s, x - p.textWidth(s, 18) / 2, y, 18, LIGHT);
    }

    /** The same as the picture that the owner has approved, by the real classes. Open build/pictures/figures-*.html to look at it. */
    @Test
    public void drawThePage() throws IOException {
        Executor now = Runnable::run;
        for (Coat coat : Coat.values()) {
            Figures f = new Figures(SvgPen::make, now, () -> { });
            SvgPen p = new SvgPen();
            f.begin(coat, S);
            p.text("Figures of Radar, all to one scale", 32, 36, 24, LIGHT);
            Object[][] row = {{Figure.OWN, 80, "Own car"}, {Figure.CAR, 188, "Car"}, {Figure.VAN, 296, "Van"}, {Figure.BUS, 426, "Bus"},
                    {Figure.TRUCK, 568, "Lorry"}, {Figure.THREE_WHEELER, 690, "Three-wheeler"}, {Figure.MOTORCYCLE, 808, "Motorcycle"},
                    {Figure.BICYCLE, 906, "Bicycle"}, {Figure.PERSON, 1000, "Person"}, {Figure.ANIMAL, 1098, "Dog"}, {Figure.COW, 1206, "Cow"}};
            for (Object[] o : row) {
                Figure figure = (Figure) o[0];
                f.draw(p, figure, (int) o[1], figure.upright() ? 302 : 272, 0, Look.SEEN, 1, 1);
                word(p, (String) o[2], (int) o[1], 506);
            }
            f.begin(coat, 30);
            p.text("Kind not known", 32, 573, 22, LIGHT);
            p.text("How it is known", 560, 573, 22, LIGHT);
            Object[][] forms = {{2.7f, 84, "Small"}, {4.3f, 190, "Vehicle"}, {7f, 310, "Long"}};
            for (Object[] o : forms) {
                f.draw(p, Figure.of(Kind.VEHICLE, (float) o[0]), (int) o[1], 724, 0, Look.SEEN, 1, 1);
                word(p, (String) o[2], (int) o[1], 866);
            }
            f.draw(p, Figure.of(Kind.OBJECT), 432, 724, 0, Look.SEEN, 1, 1);
            word(p, "Something", 432, 866);
            f.draw(p, Figure.CAR, 620, 724, 0, Look.SEEN, 1, 1);
            word(p, "Seen now", 620, 866);
            f.draw(p, Figure.CAR, 752, 724, 0, Look.EXPECTED, 1, 1);
            word(p, "Expected", 752, 866);
            Figures.patch(p, coat, 890, 724, 51, 91, 1);
            f.draw(p, Figure.VEHICLE, 890, 724, 0, Look.SEEN, 1, 0.6f);
            word(p, "Place not sure", 890, 866);
            f.begin(coat, 42);
            f.trail(p, Figure.MOTORCYCLE, 1036, 704, 0, Look.WARNING, 4.4f);
            f.draw(p, Figure.MOTORCYCLE, 1036, 704, 0, Look.WARNING, 1, 1);
            word(p, "Careful", 1036, 866);
            f.trail(p, Figure.MOTORCYCLE, 1176, 704, 0, Look.DANGER, 4.4f);
            f.draw(p, Figure.MOTORCYCLE, 1176, 704, 0, Look.DANGER, 1, 1);
            word(p, "Danger", 1176, 866);
            write("figures-" + coat.name().toLowerCase(Locale.ROOT), p.page(1280, 900, coat.ground));
        }
        others();
    }

    /** What is not on the first page: the rare ones, alerts on others, turns, tones, and all in the small size of the home screen. */
    private static void others() throws IOException {
        Coat coat = Coat.GRAPHITE;
        Figures f = new Figures(SvgPen::make, Runnable::run, () -> { });
        SvgPen p = new SvgPen();
        f.begin(coat, 24);
        int x = 0;
        for (Figure figure : Figure.values()) {
            x += 62;
            f.draw(p, figure, x, 140, 0, Look.SEEN, 1, 1);
            f.draw(p, figure, x, 400, 0, Look.WARNING, 1, 1);
            f.draw(p, figure, x, 660, 0, Look.EXPECTED, 1, 1);
        }
        for (int i = 0; i < 4; i++) {
            f.draw(p, Figure.CAR, 80 + 130 * i, 850, 90 * i, Look.SEEN, 1, 1);
            f.draw(p, Figure.CAR, 600 + 70 * i, 850, 0, Look.SEEN, new float[]{0.9f, 0.76f, 0.62f, 0.45f}[i], 1);
        }
        f.draw(p, Figure.CAR, 900, 850, 0, Look.NOTICE, 1, 1);
        f.draw(p, Figure.PERSON, 960, 870, 0, Look.DANGER, 1, 1);
        f.draw(p, Figure.LONGEST_VEHICLE, 1130, 850, 90, Look.SEEN, 0.76f, 1);
        write("figures-more", p.page(1280, 960, coat.ground));
    }

    private static void write(String name, String page) throws IOException {
        File folder = new File("build/pictures");
        assertTrue(folder.isDirectory() || folder.mkdirs());
        Files.write(new File(folder, name + ".html").toPath(), page.getBytes(StandardCharsets.UTF_8));
    }
}
