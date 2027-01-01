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
        /** Sides whose road is hatched, and alerts on the halo. */
        int hatched, alerts;
        int cameras, dashes, pictures, stars;
        /** Strength of the blue light of each side. */
        final List<Float> lights = new ArrayList<>();
        /** The own car and signs of an alert, in the order of the drawing. */
        final List<String> order = new ArrayList<>();
        /** What was pulled to its place on the road, in the order of the drawing: true for the broken outline of an expected one. */
        final List<Boolean> pulled = new ArrayList<>();
        /** So many of them were drawn before the first text. */
        int beforeTexts = -1;
        final Set<Integer> colors = new HashSet<>();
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
        public void dashes(float[] corners, int color, float width, float on, float off) {
            colors.add(color);
            dashes++;
        }

        @Override
        public void masked(Fade f, Figures.Drawing d) {
            int before = hatched;
            d.draw(this);
            hatched = before + 1;
        }

        @Override
        public void circle(float x, float y, float r, int color, float width) {
            colors.add(color);
        }

        @Override
        public void oval(float x, float y, float rx, float ry, int color, float width) {
            colors.add(color);
        }

        @Override
        public void box(float l, float t, float r, float b, float round, int color, float width) {
            colors.add(color);
        }

        @Override
        public void area(float[] corners, int color, float width) {
            colors.add(color);
            if (corners == Signs.CAMERA) cameras++;
            if (corners.length == 32) stars++;
            // Only the band of the halo has so many corners.
            if (width == 0 && corners.length > 60 && warns(color)) alerts++;
        }

        @Override
        public void area(float[] corners, Fade f, float width) {
            fade(f);
        }

        @Override
        public void picture(Picture p, float left, float top, float tone, int ground, float strength) {
            Notes n = ((Part) p).notes;
            colors.addAll(n.colors);
            dashes += n.dashes;
            stars += n.stars;
            pictures++;
            for (Palette t : Palette.values()) if (n.colors.contains(Palette.mix(t.blue, 0xFFFFFFFF, 0.08f)) && lights.size() < 4) {
                lights.add(strength);
                break;
            }
            if (n.colors.contains(0xFFCFE4FF)) order.add("own");
            else if (n.colors.contains(Palette.RING)) order.add("danger");
        }

        @Override
        public void pulled(Picture p, float[] m, float tone, int ground, float strength) {
            super.pulled(p, m, tone, ground, strength);
            pulled.add(((Part) p).notes.dashes > 0);
        }

        @Override
        public void text(String s, float left, float mid, float size, int color) {
            texts.add(s);
            if (beforeTexts < 0) beforeTexts = pulled.size();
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
        d.ground(n, stage, state, state.drive.linesMs != CarState.Drive.NO_LINES);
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
                        assertFalse(theme + " " + k + " " + Integer.toHexString(c), warns(c) || green(c));
                    }
                }
            }
        }
        assertTrue("the test sees a warning", warns(Palette.alert(AlertLevel.WARNING)[1]) && warns(Palette.alert(AlertLevel.DANGER)[1]));
        assertTrue("and a green", green(0xFF34C759) && green(0x8030A050));
    }

    /** In the Teal theme a whole halo in its own colour would read as "all good". */
    @Test
    public void theHaloIsBlueInEveryTheme() {
        for (Palette p : Palette.values()) assertTrue(p.name(), (p.blue & 255) > (p.blue >> 8 & 255) + 20);
    }

    // --- How each side is watched

    @Test
    public void aSideThatIsNotWatchedIsHatchedAndSaysSo() {
        Notes n = draw(520, 392, state(live(Place.REAR, none), dark(Place.LEFT), live(Place.RIGHT, null)));
        assertTrue("nobody has looked anywhere yet", n.lights.isEmpty());
        assertEquals("no camera, no picture, nobody looks at it: all the same", 3, n.hatched);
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
        assertEquals(4, n.lights.size());
        assertEquals(0, n.hatched);
        assertFalse("its light is in pieces", n.colors.equals(draw(520, 392, seen(Watch.YES, 10_000)).colors) && n.texts.isEmpty());
        assertTrue(n.texts.contains("Partly watched") || n.hatched == 0);
    }

    /** The halo may never look newer than the last look. */
    @Test
    public void anOldLookHasOnlyTheGroove() {
        Notes now = draw(520, 392, seen(Watch.YES, 10_000), "GRAPHITE", 10_000);
        Notes old = draw(520, 392, seen(Watch.YES, 6_000), "GRAPHITE", 10_000);
        assertEquals(Collections.nCopies(4, 0.78f), now.lights);
        assertEquals("one light less", Collections.nCopies(3, 0.78f), old.lights);
    }

    /** Else the figure would stand on half of the words. */
    @Test
    public void onASideThatIsTooSlowTheFigureOfTheAlertStandsInsteadOfTheWords() {
        Scene s = add(new Scene(), 1, Kind.PERSON, 0.2f, 0.3f, 0.4f, 0.9f);
        for (AlertLevel l : new AlertLevel[]{AlertLevel.NONE, AlertLevel.WARNING}) {
            s.levels[0] = l;
            Notes n = draw(520, 392, state(new CarState.Camera("rec:right", Place.RIGHT, true, Watch.NOT, s, true, l, false)));
            assertEquals("all sides are dark", 4, n.hatched);
            assertEquals("beside the road is room for both", 4, Collections.frequency(n.texts, "Not watched"));
            n = draw(360, 240, state(new CarState.Camera("rec:right", Place.RIGHT, true, Watch.NOT, s, true, l, false)));
            assertEquals(l == AlertLevel.NONE ? 4 : 3, Collections.frequency(n.texts, "Not watched"));
        }
    }

    // --- Alerts

    @Test
    public void aWarningAndADangerColourTheirSide() {
        for (AlertLevel l : new AlertLevel[]{AlertLevel.WARNING, AlertLevel.DANGER}) {
            Notes n = draw(520, 392, state(live(Place.LEFT, none, l, false), live(Place.REAR, none)));
            assertEquals(1, n.alerts);
            assertTrue(n.colors.stream().anyMatch(CarDrawingTest::warns));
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
            assertTrue(draw(z[0], z[1], state(live(Place.REAR, none, AlertLevel.NOTICE, true))).stars > 0);
            assertFalse(draw(z[0], z[1], state(live(Place.REAR, none))).stars > 0);
        }
    }

    // --- Things

    @Test
    public void everyKindIsOneFigureAndASignIsNone() {
        for (Kind k : EnumSet.allOf(Kind.class)) {
            Scene s = add(new Scene(), 1, k, 0.4f, 0.3f, 0.6f, 0.6f);
            for (int[] z : SIZES) {
                int more = draw(z[0], z[1], state(live(Place.REAR, s))).pictures - draw(z[0], z[1], state(live(Place.REAR, none))).pictures;
                assertTrue(k.name() + " " + more, k.group == Kind.Group.SIGN ? more == 0 : more > 0);
            }
        }
    }

    @Test
    public void howSureAPlaceIsCanBeSeen() {
        Metres m = new Metres();
        AroundThing t = m.add(Kind.CAR, 0, 6, Lane.OWN);
        Notes n = draw(520, 392, m.state());
        assertEquals(0, n.dashes);
        t.exact = false;
        assertEquals("a patch", n.pictures + 1, draw(520, 392, m.state()).pictures);
        t.exact = true;
        t.state = AroundThing.State.CARRIED;
        assertEquals("a broken outline", 1, draw(520, 392, m.state()).dashes);
    }

    @Test
    public void whatHasNoRoomIsCounted() {
        Scene s = new Scene();
        for (int i = 0; i < 15; i++) add(s, i, Kind.CAR, 0.45f, 0.3f, 0.55f, 0.6f);
        Placed things = new Placed();
        things.update(state(live(Place.REAR, s)), new Stage(256, 487, 18, true, Stage.Scale.DRIVE), 0);
        int more = things.more[Place.REAR.ordinal()];
        assertTrue(more > 5);
        assertTrue(draw(256, 487, state(live(Place.REAR, s))).texts.contains("+" + more));
        s.count = 1;
        assertFalse(draw(256, 487, state(live(Place.REAR, s))).said().contains("+"));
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
            float[] at = {0, 0};
            Quiet p = new Quiet() {
                @Override
                public void text(String s, float left, float middle, float size, int color) {
                    if (s.startsWith("Always") || s.startsWith("look")) at[0] = middle + size / 2;
                    if (s.equals("Seen now")) at[1] = middle - size / 2;
                    assertTrue(s, middle + size / 2 < z[1]);
                }

                @Override
                public float textWidth(String s, float size) {
                    return s.length() * size * 0.5f;
                }
            };
            Stage s = new Stage(z[0], z[1], 18, true, Stage.Scale.DRIVE);
            CarState state = new CarState(Collections.singletonList(live(Place.REAR, none)), CarState.Say.NOTHING, null, null, 0, STANDS);
            Placed things = new Placed();
            things.update(state, s, 0);
            new CarDrawing(TEXTS, new Figures(Notes::make, Runnable::run, () -> { })).live(p, s, state, things, new Ring());
            assertTrue(z[0] + "x" + z[1], at[0] > 0 && (at[1] == 0 || at[1] > at[0]));
        }
    }

    /** The feet are the place, so whoever stands close behind the car is drawn over it. */
    @Test
    public void aPersonCloseBehindTheCarIsNotHiddenByIt() {
        Metres m = new Metres();
        AroundThing t = m.add(Kind.PERSON, 0, -3, Lane.OWN);
        m.mark(Place.REAR, t, 5, AlertLevel.DANGER);
        CarState state = m.state(CarState.Say.NOTHING, new CarState.Drive(true, 3, CarState.Drive.NO_LINES));
        List<String> order = draw(520, 392, state).order;
        assertEquals("own", order.get(0));
        assertEquals("danger", order.get(order.size() - 1));
    }

    @Test
    public void theMessageWhileRadarIsStopped() {
        Notes n = draw(520, 392, CarState.still(Cars.message("Radar is stopped", "Nothing is watched now")));
        assertEquals(Arrays.asList("Radar is stopped", "Nothing is watched now"), n.texts);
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
        assertFalse("the ground is drawn again without the words", all.sameGround(new CarState(dark, CarState.Say.NOTHING)));
        List<CarState.Camera> one = Arrays.asList(live(Place.REAR, none), dark(Place.LEFT));
        Notes n = draw(520, 392, new CarState(one, Cars.message("Radar has no pictures", "")));
        assertTrue("one picture is live", n.texts.contains("Not watched") && !n.said().contains("no pictures"));
    }

    @Test
    public void noWordSoundsLikeAPromise() {
        String all = String.join(" ", TEXTS.legend).toLowerCase(Locale.ROOT);
        for (String bad : new String[]{"clear", "free", "safe"}) assertFalse(all.contains(bad));
    }

    /** The plate has room for every name that an alert can have, without cutting one. */
    @Test
    public void theLongestWordsOfAnAlertFit() {
        String[] all = {"Something moved near the car", "Closing in fast on what is ahead", "Traffic from behind before opening a door", "Too close behind the vehicle ahead",
                "Low obstacle (experimental)", "Camera lost or picture frozen", "Lens dirty, covered or dazzled", "Three-wheeler", "Traffic light"};
        for (String what : all) {
            for (int[] z : new int[][]{{520, 392}, {720, 488}, {1280, 720}}) {
                String brief = what + ", top view";
                CarState state = new CarState(Collections.singletonList(live(Place.REAR, none, AlertLevel.DANGER, false)),
                        Cars.alert(AlertLevel.DANGER, "Danger: " + brief, brief));
                String said = draw(z[0], z[1], state).said();
                assertTrue(said, said.contains("Danger") && said.contains(what + " top view"));
            }
        }
    }

    /** What an alert is about is there at once, though no picture of it is ready yet. */
    @Test
    public void anAlertDoesNotWaitForItsPicture() {
        Metres m = new Metres();
        AroundThing t = m.add(Kind.CAR, 0, -5, Lane.OWN);
        m.mark(Place.REAR, t, 5, AlertLevel.DANGER);
        Stage s = new Stage(720, 488, 18, true, Stage.Scale.DRIVE);
        Placed things = new Placed();
        things.update(m.state(), s, 0);
        List<Integer> red = new ArrayList<>();
        new CarDrawing(TEXTS, new Figures(Notes::make, r -> { }, () -> { })).live(new Quiet() {
            @Override
            public void area(float[] corners, int color, float width) {
                if (width == 0 && corners.length == 8 && warns(color)) red.add(color);
            }
        }, s, m.state(), things, new Ring());
        assertTrue("its rear and its top", red.size() >= 2);
    }

    // --- Nobody without metal around him is hidden

    /** A two-wheeler that is only expected now lies behind a bus, and another one behind a van. */
    @Test
    public void anExpectedTwoWheelerIsNotHiddenByAVehicle() {
        for (int[] z : new int[][]{{720, 488}, {1280, 720}, {360, 240}}) {
            for (int side = -1; side <= 1; side += 2) {
                Metres m = new Metres();
                m.add(side < 0 ? Kind.BUS : Kind.VAN, side * 3.4, side < 0 ? 5.5 : 1.2, side < 0 ? Lane.LEFT : Lane.RIGHT);
                AroundThing t = m.add(Kind.MOTORCYCLE, side * 3.2, side < 0 ? 12.6 : 4.8, side < 0 ? Lane.LEFT : Lane.RIGHT);
                t.state = AroundThing.State.CARRIED;
                t.ageMs = 300;
                Notes n = draw(z[0], z[1], m.state());
                assertTrue(z[0] + " " + side + ": its outline lies over the vehicle", n.pulled.get(n.pulled.size() - 1));
            }
        }
        Metres m = new Metres();
        m.add(Kind.CAR, -3.4, -6, Lane.LEFT);
        m.add(Kind.MOTORCYCLE, 3.2, 6, Lane.RIGHT).state = AroundThing.State.CARRIED;
        assertEquals("one that nothing covers is drawn once", 1, Collections.frequency(draw(720, 488, m.state()).pulled, true));
    }

    /** The sign that says how many more there are. */
    @Test
    public void theNumberOfTheOthersLiesBelowTwoWheelersAndSigns() {
        Metres m = new Metres();
        for (int i = 0; i < 9; i++) m.add(Kind.CAR, 3.4, i * 0.5, Lane.RIGHT);
        m.add(Kind.MOTORCYCLE, 4.4, 0.4, Lane.RIGHT);
        m.add(Kind.PERSON, 4.6, -0.6, Lane.RIGHT);
        Placed things = new Placed();
        Stage stage = new Stage(720, 488, 18, true, Stage.Scale.DRIVE);
        things.update(m.state(), stage, 0);
        int right = Place.RIGHT.ordinal();
        assertTrue(things.more[right] > 0);
        for (int i = 0; i < things.count; i++) {
            Things.Thing t = things.all[i];
            if (t.form != Form.TWO && !t.form.sign()) continue;
            assertTrue("it stands beside them", Math.abs(t.y - things.moreY[right]) > 1.5f);
        }
        Notes n = draw(720, 488, m.state());
        assertTrue(n.texts.get(0), n.texts.get(0).startsWith("+"));
        // The rider with the shadow, and the sign.
        assertTrue(n.beforeTexts + " of " + n.pulled.size(), n.pulled.size() - n.beforeTexts >= 3);
    }
}
