/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static com.hadesvault.radar.car.Cars.add;
import static com.hadesvault.radar.car.Cars.dark;
import static com.hadesvault.radar.car.Cars.live;
import static com.hadesvault.radar.car.Cars.state;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.hadesvault.radar.Watch;
import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.around.AroundThing;
import com.hadesvault.radar.core.around.Lane;
import com.hadesvault.radar.core.around.Way;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** What is drawn, and above all what is not. */
public class CarDrawingTest {
    static final CarDrawing.Texts TEXTS = new CarDrawing.Texts(new String[]{"Not watched", "Starting", "Partly watched", null},
            new String[]{"Top view: not watched", "Top view: starting", "Top view: partly watched", null},
            "Radar can miss things. Always look yourself.", "Radar can miss things", "Something moved",
            "Seen now", "Expected here", "Place not sure", "Time since last look");
    private static final int[][] SIZES = {{256, 487}, {256, 423}, {520, 392}, {240, 160}, {320, 180}, {914, 514}, {1280, 720}};
    private static final CarState.Drive STANDS = new CarState.Drive(false, 0, CarState.Drive.NO_LINES);
    private final Scene none = new Scene();

    /** Writes down what a surface would show. A letter is half as wide as it is high. */
    private static final class Notes extends Quiet {
        /** Of a figure, with all that is in it. */
        private static final class Part implements Picture {
            final Notes notes;
            final int bytes;

            Part(Notes notes, int bytes) {
                this.notes = notes;
                this.bytes = bytes;
            }

            @Override
            public int bytes() {
                return bytes;
            }
        }

        final List<String> texts = new ArrayList<>();
        int hatched;
        int cameras;
        /** Broken arcs of what is not watched, dotted ones of what is partly watched, and whole ones. */
        int broken, dotted, whole;
        /** Arcs of an alert. */
        int alerts;
        int ovals, dashes, areas, pictures;
        /** Shares of the light at the lens of each view, as alpha. */
        final List<Integer> lights = new ArrayList<>();
        private Fade light;
        final Set<Integer> colors = new HashSet<>();
        final Set<Shape> shapes = new HashSet<>();
        private final float[] offsets = new float[8];
        private final float[] scales = {1, 0, 0, 0, 0, 0, 0, 0};
        private int depth;
        private int width;
        private int height;
        private float middle;
        float least = Float.MAX_VALUE;

        static Picture make(int w, int h, Figures.Drawing d) {
            Notes n = new Notes();
            d.draw(n);
            return new Part(n, 4 * w * h);
        }

        private void fade(Fade f) {
            for (int c : f.colors) colors.add(c);
        }

        @Override
        public void push(float x, float y, float scale, float turn) {
            depth++;
            offsets[depth] = x;
            scales[depth] = scales[depth - 1] * scale;
            if (depth == 1) middle = y;
        }

        @Override
        public void pop() {
            depth--;
        }

        @Override
        public void fill(Shape s, int color) {
            colors.add(color);
            shapes.add(s);
        }

        @Override
        public void fill(Shape s, Fade f) {
            fade(f);
            shapes.add(s);
        }

        @Override
        public void stroke(Shape s, int color, float width) {
            colors.add(color);
            shapes.add(s);
            if (s == Shape.CAMERA) cameras++;
        }

        @Override
        public void soft(Shape s, int color, float width, float blur) {
            colors.add(color);
        }

        @Override
        public void dashes(Shape s, int color, float width, float on, float off) {
            colors.add(color);
            dashes++;
        }

        @Override
        public void circle(float x, float y, float r, int color, float width) {
            colors.add(color);
        }

        @Override
        public void oval(float x, float y, float rx, float ry, int color, float width) {
            colors.add(color);
            ovals++;
        }

        @Override
        public void arc(float x, float y, float rx, float ry, float start, float sweep, int color, float width, float on, float off) {
            colors.add(color);
            if (on > 0) dotted++;
            else whole++;
        }

        @Override
        public void broken(float x, float y, float rx, float ry, float start, float sweep, int color, float width, float on, float off) {
            colors.add(color);
            broken++;
        }

        @Override
        public void arc(float x, float y, float rx, float ry, float start, float sweep, Fade f, float width) {
            fade(f);
            alerts++;
        }

        @Override
        public void box(float l, float t, float r, float b, float round, int color, float width) {
            colors.add(color);
        }

        @Override
        public void area(float[] corners, int color, float width) {
            colors.add(color);
            areas++;
        }

        @Override
        public void area(float[] corners, Fade f, float width) {
            fade(f);
            if (f.radius == 0) return;
            // One light is drawn several times, for its soft edge.
            if (f == light) lights.set(lights.size() - 1, lights.get(lights.size() - 1) + (f.colors[0] >>> 24));
            else lights.add(f.colors[0] >>> 24);
            light = f;
        }

        @Override
        public void hatch(float[] corners, float gap, int color, float width) {
            hatched++;
            colors.add(color);
        }

        @Override
        public void picture(Picture p, float left, float top, float tone, int ground, float strength) {
            Notes n = ((Part) p).notes;
            colors.addAll(n.colors);
            shapes.addAll(n.shapes);
            dashes += n.dashes;
            pictures++;
        }

        @Override
        public void text(String s, float left, float mid, float size, int color) {
            texts.add(s);
            colors.add(color);
            float unit = scales[depth];
            least = Math.min(least, size * unit);
            float l = offsets[depth] + left * unit;
            float r = l + textWidth(s, size) * unit;
            assertTrue(s + " from " + l + " to " + r + " of " + width, l >= -1 && r <= width + 1);
            float y = (depth > 0 ? middle : 0) + mid * unit;
            assertTrue(s + " at " + y + " of " + height, y - size * unit * 0.6f >= -1 && y + size * unit * 0.6f <= height + 1);
        }

        @Override
        public float textWidth(String s, float size) {
            return s.length() * size * 0.5f;
        }

        String said() {
            return String.join(" ", texts);
        }
    }

    private static Notes draw(int w, int h, CarState state) {
        return draw(w, h, state, "GRAPHITE", 0);
    }

    /** @param ms how long it has been like this */
    private static Notes draw(int w, int h, CarState state, String theme, long ms) {
        Notes n = new Notes();
        n.width = w;
        n.height = h;
        Stage stage = new Stage(w, h, 18, true, new Stage.Choice().of(state.drive.back, state.drive.kmh, 0));
        Placed things = new Placed();
        things.update(state, stage, 0);
        if (ms > 0) things.update(state, stage, ms);
        Ring ring = new Ring();
        ring.update(state, ms);
        CarDrawing d = new CarDrawing(TEXTS, new Figures(Notes::make, Runnable::run, () -> { }));
        d.theme(theme);
        d.ground(n, stage, state, ring, state.drive.linesMs != CarState.Drive.NO_LINES);
        d.live(n, stage, state, things, ring);
        d.message(n, stage, state);
        assertEquals("every push has its pop", 0, n.depth);
        assertTrue("texts of " + n.least, n.texts.isEmpty() || n.least > 17.9f);
        return n;
    }

    /** Yellow or red, however transparent. */
    private static boolean warns(int color) {
        int r = color >> 16 & 255;
        return color >>> 24 > 0 && r > 100 && r > 1.5f * (color & 255);
    }

    private static boolean green(int color) {
        int g = color >> 8 & 255;
        return color >>> 24 > 0 && g > 70 && g > 1.15f * (color >> 16 & 255) && g > 1.15f * (color & 255);
    }

    private static CarState.Camera seen(Place p, Watch w, long answeredMs) {
        return new CarState.Camera("rec:" + p, p, true, w, new Scene(), false, AlertLevel.NONE, false, true, answeredMs);
    }

    private static CarState seen(Watch rear, long rearMs) {
        List<CarState.Camera> all = new ArrayList<>();
        for (Place p : CarState.SIDES) all.add(p == Place.REAR ? seen(p, rear, rearMs) : seen(p, Watch.YES, 10_000));
        return new CarState(all, CarState.Say.NOTHING, null, null, 10_000);
    }

    // --- Colours

    /** Colour means an alert and nothing else, and no theme has a green that would mean "go". */
    @Test
    public void nothingWarnsWithoutAnAlertAndNothingIsGreen() {
        for (Palette theme : Palette.values()) {
            for (Kind k : Kind.values()) {
                Metres m = new Metres();
                m.answeredMs = 1;
                m.add(k, 0, 6, Lane.OWN);
                m.add(k, 3.4, 9, Lane.RIGHT).way = Way.ONCOMING;
                m.add(k, -2, -6, Lane.UNCLEAR).exact = false;
                m.add(k, 4, -6, Lane.RIGHT).state = AroundThing.State.CARRIED;
                CarState all = m.state(CarState.Say.NOTHING, new CarState.Drive(false, 0, 1));
                for (int[] z : new int[][]{{520, 392}, {240, 160}, {1280, 720}}) {
                    for (int c : draw(z[0], z[1], all, theme.name(), 0).colors) {
                        // The own car has dull rear lights.
                        if ((c & 0xFFFFFF) != 0x8E4A4C) assertFalse(theme + " " + k + " " + Integer.toHexString(c), warns(c) || green(c));
                    }
                }
            }
        }
        assertTrue("the test sees a warning", warns(Palette.alert(AlertLevel.WARNING)[1]) && warns(Palette.alert(AlertLevel.DANGER)[1]));
        assertTrue("and a green", green(0xFF34C759) && green(0x8030A050));
    }

    /** In the Teal theme a whole ring in its own colour would read as "all good". */
    @Test
    public void theRingIsBlueInEveryTheme() {
        for (Palette p : Palette.values()) assertTrue(p.name(), (p.arc & 255) > (p.arc >> 8 & 255) + 20);
    }

    /** Colour means an alert and nothing else, also in the small symbols. */
    @Test
    public void theSmallSymbolsHaveNoWarmColour() {
        for (int c : new int[]{0xFFF08A24, 0xFFD33A2C, 0xFFF2C14E, 0xFF000000, 0xFFFFFFFF, 0xFF7C4A2A}) {
            float[] in = {c >> 16 & 0xFF, c >> 8 & 0xFF, c & 0xFF, 255, 1};
            float[] out = new float[4];
            for (int i = 0; i < 20; i++) out[i / 5] += Palette.CALM[i] * in[i % 5];
            String name = Integer.toHexString(c);
            assertTrue(name, out[0] < out[1] && out[1] < out[2] && out[2] <= 255);
            assertTrue(name + " is nearly grey", out[2] - out[0] <= 30);
            assertEquals(255, out[3], 0);
        }
    }

    // --- How each side is watched

    @Test
    public void aSideThatIsNotWatchedIsHatchedAndSaysSo() {
        Notes n = draw(520, 392, state(live(Place.REAR, none), dark(Place.LEFT), live(Place.RIGHT, null)));
        assertEquals(1, n.lights.size());
        assertEquals("no camera, no picture, nobody looks at it: all the same", 3, n.hatched);
        assertEquals(3, n.broken);
        assertEquals(3, Collections.frequency(n.texts, "Not watched"));
        assertEquals("with the sign of a camera that is off", 3, n.cameras);
        n = draw(520, 392, state(dark(Place.TOP)));
        assertEquals("the view from above was for all sides", 4, n.hatched);
        assertTrue(n.lights.isEmpty());
        n = draw(520, 392, CarState.still(CarState.Say.NOTHING));
        assertTrue("the still picture says nothing", n.texts.isEmpty() && n.hatched == 0 && n.lights.isEmpty());
    }

    @Test
    public void anUnwatchedSideIsSaidOnEverySizeAndInEveryScale() {
        for (int[] z : SIZES) {
            for (CarState.Drive drive : new CarState.Drive[]{STANDS, new CarState.Drive(false, 60, 1), new CarState.Drive(true, 3, CarState.Drive.NO_LINES)}) {
                for (Place p : CarState.SIDES) {
                    CarState.Camera[] all = new CarState.Camera[4];
                    for (Place q : CarState.SIDES) all[q.ordinal()] = q == p ? dark(q) : live(q, none);
                    Notes n = draw(z[0], z[1], new CarState(Arrays.asList(all), CarState.Say.NOTHING, null, null, 0, drive));
                    assertTrue(z[0] + " " + p + ": " + n.said(), n.said().contains("Not watched"));
                    assertEquals(1, n.hatched);
                    assertTrue("and that Radar can miss things", n.said().contains("Radar can miss things"));
                }
            }
        }
    }

    @Test
    public void startingAndPartlyLookDifferent() {
        Notes n = draw(520, 392, seen(Watch.STARTING, 0));
        assertTrue(n.texts.contains("Starting"));
        assertEquals(1, n.hatched);
        n = draw(520, 392, seen(Watch.PARTLY, 10_000));
        assertEquals("a dotted arc", 1, n.dotted);
        assertEquals(0, n.hatched);
        assertTrue("less light", n.lights.get(1) < n.lights.get(0));
    }

    /** The ring may never look newer than the last look. */
    @Test
    public void anOldLookHasOnlyTheGrooveAndLittleLight() {
        Notes now = draw(520, 392, seen(Watch.YES, 10_000), "GRAPHITE", 10_000);
        Notes old = draw(520, 392, seen(Watch.YES, 6_000), "GRAPHITE", 10_000);
        assertEquals("one arc less", now.whole - 1, old.whole);
        assertTrue(old.lights.get(1) < old.lights.get(0) / 2);
        assertEquals(now.lights.get(1), now.lights.get(0));
    }

    /** Else the figure would stand on half of the words. */
    @Test
    public void onASideThatIsTooSlowTheFigureOfTheAlertStandsInsteadOfTheWords() {
        Scene s = add(new Scene(), 1, Kind.PERSON, 0.2f, 0.3f, 0.4f, 0.9f);
        for (AlertLevel l : new AlertLevel[]{AlertLevel.NONE, AlertLevel.WARNING}) {
            s.levels[0] = l;
            Notes n = draw(520, 392, state(new CarState.Camera("rec:right", Place.RIGHT, true, Watch.NOT, s, true, l, false)));
            assertEquals("all sides are dark", 4, n.hatched);
            assertEquals(l == AlertLevel.NONE ? 4 : 3, Collections.frequency(n.texts, "Not watched"));
        }
    }

    // --- Alerts

    @Test
    public void aWarningAndADangerColourTheirSide() {
        for (AlertLevel l : new AlertLevel[]{AlertLevel.WARNING, AlertLevel.DANGER}) {
            int strong = Palette.alert(l)[1];
            Notes n = draw(520, 392, state(live(Place.LEFT, none, l, false), live(Place.REAR, none)));
            assertEquals(1, n.alerts);
            assertTrue(n.colors.contains(strong));
            assertEquals("around everything", 4, draw(520, 392, state(live(Place.TOP, none, l, false))).alerts);
            CarState.Camera lost = new CarState.Camera("cam:1", Place.REAR, false, Watch.NOT, null, l, false);
            n = draw(520, 392, state(lost));
            assertEquals("a lost camera too, but it has no light", 1, n.alerts);
            assertTrue(n.lights.isEmpty() && n.hatched == 4);
        }
        Notes n = draw(520, 392, state(live(Place.LEFT, none, AlertLevel.NOTICE, false)));
        assertEquals("a notice is not that urgent", 0, n.alerts);
    }

    /** The view from above says no side, so its alert stands around all of them, whatever cameras they have. */
    @Test
    public void anAlertOfTheViewFromAboveIsSeenThoughEachSideHasItsOwnCamera() {
        for (AlertLevel l : new AlertLevel[]{AlertLevel.WARNING, AlertLevel.DANGER}) {
            Notes n = draw(520, 392, state(live(Place.TOP, none, l, false), live(Place.FRONT, none), live(Place.REAR, none), live(Place.LEFT, none),
                    live(Place.RIGHT, none)));
            assertEquals(4, n.alerts);
            assertTrue(n.colors.contains(Palette.alert(l)[1]));
        }
    }

    /** All sides have their own camera and are watched, so only its own words tell that the view from above is lost. */
    @Test
    public void aLostViewFromAboveIsSaid() {
        for (int[] z : SIZES) {
            CarState.Camera[] all = {live(Place.TOP, none), live(Place.FRONT, none), live(Place.REAR, none), live(Place.LEFT, none), live(Place.RIGHT, none)};
            assertFalse(draw(z[0], z[1], state(all)).said().contains("Top view"));
            all[0] = dark(Place.TOP);
            assertTrue(draw(z[0], z[1], state(all)).said().contains("Top view: not watched"));
        }
        assertFalse("the sides say it", draw(520, 392, state(dark(Place.TOP), live(Place.REAR, none))).said().contains("Top view"));
    }

    @Test
    public void theAlertOrTheFixedSentenceIsAlwaysThere() {
        CarState.Say say = Cars.alert(AlertLevel.WARNING, "Careful: Something moved near the car, rear", "Something moved near the car, rear");
        for (int[] z : SIZES) {
            CarState alert = new CarState(Collections.singletonList(live(Place.REAR, none, AlertLevel.WARNING, true)), say);
            String all = draw(z[0], z[1], alert).said();
            assertTrue(all, all.contains("Something moved") && !all.contains("miss things"));
            all = draw(z[0], z[1], state(live(Place.REAR, none))).said();
            assertTrue(all, all.contains("can miss"));
        }
    }

    @Test
    public void somethingMoved() {
        for (int[] z : SIZES) {
            assertTrue(draw(z[0], z[1], state(live(Place.REAR, none, AlertLevel.NOTICE, true))).shapes.contains(Shape.MOVED_SPOT));
            assertFalse(draw(z[0], z[1], state(live(Place.REAR, none))).shapes.contains(Shape.MOVED_SPOT));
        }
    }

    // --- Things

    @Test
    public void everyKindIsOneFigureAndASignIsNone() {
        for (Kind k : EnumSet.allOf(Kind.class)) {
            Scene s = add(new Scene(), 1, k, 0.4f, 0.3f, 0.6f, 0.6f);
            for (int[] z : SIZES) {
                // The own car is one.
                assertEquals(k.name(), k.group == Kind.Group.SIGN ? 1 : 2, draw(z[0], z[1], state(live(Place.REAR, s))).pictures);
            }
        }
    }

    @Test
    public void howSureAPlaceIsCanBeSeen() {
        Metres m = new Metres();
        AroundThing t = m.add(Kind.CAR, 0, 6, Lane.OWN);
        Notes n = draw(520, 392, m.state());
        assertTrue(n.ovals == 0 && n.dashes == 0);
        t.exact = false;
        assertTrue("a patch", draw(520, 392, m.state()).ovals > 0);
        t.exact = true;
        t.state = AroundThing.State.CARRIED;
        assertEquals("a broken outline", 1, draw(520, 392, m.state()).dashes);
    }

    @Test
    public void whatHasNoRoomIsCounted() {
        Scene s = new Scene();
        for (int i = 0; i < 15; i++) add(s, i, Kind.CAR, 0.45f, 0.3f, 0.55f, 0.6f);
        Placed things = new Placed();
        things.update(state(live(Place.REAR, s)), new Stage(256, 487, 18, true, Stage.Scale.NEAR), 0);
        int more = things.more[Place.REAR.ordinal()];
        assertTrue(more > 5);
        assertTrue(draw(256, 487, state(live(Place.REAR, s))).texts.contains("+" + more));
        s.count = 1;
        assertFalse(draw(256, 487, state(live(Place.REAR, s))).said().contains("+"));
    }

    /** Radar cannot see behind a bus, so no light may lie there. But only when it is sure where the bus stands. */
    @Test
    public void behindABigVehicleIsAShadow() {
        for (int[] z : SIZES) {
            for (double[] at : new double[][]{{-3.6, -0.9}, {3.6, 1}, {0, 9}, {0.5, -9}}) {
                Metres m = new Metres();
                AroundThing t = m.add(Kind.BUS, at[0], at[1], Math.abs(at[0]) < 1 ? Lane.OWN : at[0] < 0 ? Lane.LEFT : Lane.RIGHT);
                Stage s = new Stage(z[0], z[1], 18, true, Stage.Scale.NEAR);
                Placed things = new Placed();
                things.update(m.state(), s, 0);
                Shadow shadow = new Shadow();
                if (things.count == 0 || !shadow.of(things.all[0], s, m.state())) continue;
                for (int i = 0; i < shadow.corners.length; i += 2) {
                    double out = Math.hypot((shadow.corners[i] - s.ringX) / s.ringRx, (shadow.corners[i + 1] - s.ringY) / s.ringRy);
                    assertTrue(z[0] + " " + at[0] + " point " + i + ": " + out, out < 1.001 || i == 0 || i == shadow.corners.length - 2);
                }
            }
        }
        Metres m = new Metres();
        AroundThing bus = m.add(Kind.BUS, -3.6, -0.9, Lane.LEFT);
        int with = draw(520, 392, m.state()).areas;
        bus.exact = false;
        assertEquals("not at a rough place", with - 1, draw(520, 392, m.state()).areas);
        bus.exact = true;
        bus.kind(Kind.CAR);
        assertEquals("not behind a car", with - 1, draw(520, 392, m.state()).areas);
    }

    // --- The words

    @Test
    public void theLegendStandsOnlyOnTheWholeScreenOfACarThatStands() {
        List<CarState.Camera> all = Collections.singletonList(live(Place.REAR, none));
        for (int kmh : new int[]{0, 20}) {
            CarState s = new CarState(all, CarState.Say.NOTHING, null, null, 0, new CarState.Drive(false, kmh, CarState.Drive.NO_LINES));
            assertEquals(kmh == 0, draw(1280, 720, s).texts.contains("Expected here"));
            assertFalse(draw(520, 392, s).texts.contains("Expected here"));
        }
        assertFalse("nobody knows how fast it is", draw(1280, 720, state(live(Place.REAR, none))).texts.contains("Expected here"));
    }

    /** Also on whole screens that are not 16:9 or small. */
    @Test
    public void theLegendNeverTouchesTheSentence() {
        for (int[] z : new int[][]{{800, 480}, {1024, 600}, {1280, 720}, {1280, 800}, {1920, 720}, {1280, 480}}) {
            List<Float> heights = new ArrayList<>();
            Quiet p = new Quiet() {
                @Override
                public void text(String s, float left, float middle, float size, int color) {
                    if (s.startsWith("Radar can") || s.equals("Expected here")) {
                        heights.add(middle);
                        heights.add(size);
                    }
                }

                @Override
                public float textWidth(String s, float size) {
                    return s.length() * size * 0.5f;
                }
            };
            Stage s = new Stage(z[0], z[1], 18, true, Stage.Scale.NEAR);
            CarState state = new CarState(Collections.singletonList(live(Place.REAR, none)), CarState.Say.NOTHING, null, null, 0, STANDS);
            new CarDrawing(TEXTS, new Figures(Notes::make, Runnable::run, () -> { })).ground(p, s, state, new Ring(), false);
            String size = z[0] + "x" + z[1] + " " + heights;
            assertTrue(size, heights.size() >= 2 && heights.get(0) > s.bottom);
            if (heights.size() < 4) continue;
            assertTrue(size, heights.get(2) - heights.get(0) > 0.55f * (heights.get(1) + heights.get(3)));
            assertTrue(size, heights.get(2) + heights.get(3) / 2 < z[1]);
        }
    }

    /** The feet are the place, so whoever stands close behind the car is drawn over it. */
    @Test
    public void aPersonCloseBehindTheCarIsNotHiddenByIt() {
        Metres m = new Metres();
        AroundThing t = m.add(Kind.PERSON, 0, -3, Lane.OWN);
        m.mark(Place.REAR, t, 5, AlertLevel.DANGER);
        List<Boolean> own = new ArrayList<>();
        Quiet p = new Quiet() {
            @Override
            public void picture(Picture q, float left, float top, float tone, int ground, float strength) {
                own.add(((Notes.Part) q).notes.shapes.contains(Shape.SEDAN));
            }
        };
        Stage s = new Stage(520, 392, 18, true, Stage.Scale.BACK);
        Placed things = new Placed();
        things.update(m.state(), s, 0);
        new CarDrawing(TEXTS, new Figures(Notes::make, Runnable::run, () -> { })).live(p, s, m.state(), things, new Ring());
        assertEquals(Arrays.asList(true, false), own);
    }

    @Test
    public void theMessageWhileRadarIsStopped() {
        Notes n = draw(520, 392, CarState.still(Cars.message("Radar is stopped", "Nothing is watched now")));
        assertEquals(Arrays.asList("Radar is stopped", "Nothing is watched now"), n.texts);
        assertTrue(n.lights.isEmpty());
        assertEquals("stopped by the driver: no warning", 0, n.cameras);
    }

    @Test
    public void withoutAnyPictureOneSignStandsAlone() {
        List<CarState.Camera> dark = Arrays.asList(dark(Place.FRONT), dark(Place.REAR), dark(Place.LEFT), dark(Place.RIGHT));
        CarState all = new CarState(dark, Cars.message("Radar has no pictures", "Put the stick in"));
        for (int[] z : SIZES) {
            Notes n = draw(z[0], z[1], all);
            assertTrue(n.said(), n.said().startsWith("Radar has no pictures Put the"));
            assertEquals(1, n.cameras);
            assertTrue(n.colors.contains(Palette.alert(AlertLevel.WARNING)[1]));
        }
        assertFalse("the ground is drawn again without the words", all.looksLike(new CarState(dark, CarState.Say.NOTHING)));
        List<CarState.Camera> one = Arrays.asList(live(Place.REAR, none), dark(Place.LEFT));
        Notes n = draw(520, 392, new CarState(one, Cars.message("Radar has no pictures", "")));
        assertTrue("one picture is live", n.texts.contains("Not watched") && !n.said().contains("no pictures"));
    }

    @Test
    public void noWordSoundsLikeAPromise() {
        String all = String.join(" ", TEXTS.legend).toLowerCase(Locale.ROOT);
        for (String bad : new String[]{"clear", "free", "safe"}) assertFalse(all.contains(bad));
    }
}
