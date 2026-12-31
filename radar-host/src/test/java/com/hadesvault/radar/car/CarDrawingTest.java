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

import com.hadesvault.radar.Marks;
import com.hadesvault.radar.Symbols;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** What is drawn, and above all what is not. */
public class CarDrawingTest {
    private static final CarDrawing.Texts TEXTS = texts();
    private final Scene none = new Scene();

    private static CarDrawing.Texts texts() {
        String[][] sides = new String[Watch.values().length][];
        String[] brief = {"Not watched", "Starting", "Partly watched", null};
        for (int i = 0; i < Watch.YES.ordinal(); i++) {
            sides[i] = new String[Place.values().length];
            for (Place p : Place.values()) sides[i][p.ordinal()] = p + ": " + brief[i];
        }
        String[] kinds = new String[Kind.values().length];
        for (Kind k : Kind.values()) kinds[k.ordinal()] = "a " + k.name().toLowerCase(Locale.ROOT);
        return new CarDrawing.Texts(sides, brief, kinds, "Radar can miss things. Look yourself.", "It can miss things", "Something moved");
    }

    /** Writes down what a surface would show. A letter is half as wide as it is high. */
    private static final class Notes implements Pen {
        final List<String> texts = new ArrayList<>();
        final List<Integer> symbols = new ArrayList<>();
        /** Texts and symbols in their order. */
        final List<String> order = new ArrayList<>();
        int glows;
        int hatched;
        int areas;
        /** Colours of the wide lines around the sides. */
        final List<Integer> edges = new ArrayList<>();
        /** Every colour that is laid on the surface. */
        final Set<Integer> colors = new HashSet<>();
        /** Colours of the outlines around the figures, by their shape. */
        final Map<Shape, Set<Integer>> strokes = new HashMap<>();
        int signs;
        /** Left edge of each arrow of the turn signal. */
        private final float[] offsets = new float[8];
        private final float[] scales = {1, 0, 0, 0, 0, 0, 0, 0};
        private int depth;
        private int width;
        private int height;
        float least = Float.MAX_VALUE;

        @Override
        public void push(float x, float y, float scale, float turn) {
            depth++;
            offsets[depth] = x;
            scales[depth] = scales[depth - 1] * scale;
            if (depth == 1) middle = y;
        }

        private float middle;

        @Override
        public void pop() {
            depth--;
        }

        @Override
        public void fill(Shape s, int color) {
            colors.add(color);
            if (s == Shape.CAMERA) signs++;
        }

        @Override
        public void fill(Shape s, Fade f) {
            for (int c : f.colors) if (c >>> 24 > 0) colors.add(c);
        }

        @Override
        public void soft(Shape s, int color, float width, float blur) {
            colors.add(color);
        }

        @Override
        public void dashes(Shape s, int color, float width, float on, float off) {
            colors.add(color);
        }

        @Override
        public void oval(float x, float y, float rx, float ry, int color, float width) {
            colors.add(color);
        }

        @Override
        public void arc(float x, float y, float rx, float ry, float start, float sweep, int color, float width, float on, float off) {
            colors.add(color);
        }

        @Override
        public void arc(float x, float y, float rx, float ry, float start, float sweep, Fade f, float width) {
            for (int c : f.colors) colors.add(c);
        }

        @Override
        public void area(float[] corners, Fade f, float width) {
            for (int c : f.colors) colors.add(c);
        }

        @Override
        public void picture(Picture p, float left, float top, float tone, int ground, float strength) {
        }

        @Override
        public void stroke(Shape s, int color, float width) {
            colors.add(color);
            strokes.computeIfAbsent(s, k -> new HashSet<>()).add(color);
        }

        @Override
        public void circle(float x, float y, float r, int color, float width) {
            colors.add(color);
        }

        @Override
        public void box(float l, float t, float r, float b, float round, int color, float width) {
            colors.add(color);
        }

        @Override
        public void area(float[] corners, int color, float width) {
            colors.add(color);
            if (width >= 7) edges.add(color);
            areas++;
        }

        @Override
        public void glow(float[] corners, float x, float y, float radius, int near, int far) {
            glows++;
            colors.add(near);
            colors.add(far);
        }

        @Override
        public void hatch(float[] corners, float gap, int color, float width) {
            hatched++;
            colors.add(color);
        }

        @Override
        public void lane(float x, float top, float bottom, int color, float width) {
            colors.add(color);
        }

        @Override
        public void text(String s, float left, float mid, float size, int color) {
            texts.add(s);
            colors.add(color);
            order.add(s);
            float unit = scales[1];
            least = Math.min(least, size * unit);
            float l = offsets[1] + left * unit;
            float r = l + textWidth(s, size) * unit;
            assertTrue(s + " from " + l + " to " + r + " of " + width, l >= -1 && r <= width + 1);
            float y = middle + mid * unit;
            assertTrue(s + " at " + y + " of " + height, y - size * unit * 0.6f >= -1 && y + size * unit * 0.6f <= height + 1);
        }

        @Override
        public float textWidth(String s, float size) {
            return s.length() * size * 0.5f;
        }

        @Override
        public void symbol(int symbol, float left, float top, float size) {
            symbols.add(symbol);
            order.add("symbol " + symbol);
        }
    }

    private static Notes draw(int w, int h, CarState state) {
        return draw(w, h, state, 0);
    }

    /** What is drawn when it has been like this for so long. */
    private static Notes after(long ms, int w, int h, Metres m) {
        return draw(w, h, m.state(), ms);
    }

    private static Notes draw(int w, int h, CarState state, long ms) {
        Notes n = new Notes();
        n.width = w;
        n.height = h;
        Stage stage = new Stage(w, h, 18, true, state.places != null);
        Things things = state.places != null ? new Placed() : new Things();
        things.update(state, stage, 0);
        if (ms > 0) things.update(state, stage, ms);
        CarDrawing d = new CarDrawing(TEXTS);
        d.ground(n, stage, state);
        d.live(n, stage, state, things);
        assertEquals("every push has its pop", 0, n.depth);
        assertTrue("texts of " + n.least, n.texts.isEmpty() || n.least > 17.9f);
        return n;
    }

    /** Yellow or red, however transparent. */
    private static boolean warns(int color) {
        int r = color >> 16 & 255;
        return color >>> 24 > 0 && r > 100 && r > 1.5f * (color & 255);
    }

    @Test
    public void nothingWarnsWithoutAnAlert() {
        Scene s = new Scene();
        int n = 0;
        for (Kind k : Kind.values()) {
            s.count = 0;
            add(s, ++n, k, 0.3f, 0.3f, 0.6f, 0.8f);
            for (int[] z : new int[][]{{540, 423}, {240, 160}}) {
                CarState all = state(live(Place.FRONT, s), live(Place.REAR, s), dark(Place.LEFT), live(Place.RIGHT, s), live(Place.TOP, s));
                for (int c : draw(z[0], z[1], all).colors) assertFalse(k + " " + Integer.toHexString(c), warns(c));
            }
        }
        for (int c : draw(540, 423, CarState.still(CarState.Say.NOTHING)).colors) assertFalse(Integer.toHexString(c), warns(c));
        assertTrue("the test sees a warning", warns(Marks.color(AlertLevel.WARNING)) && warns(Marks.color(AlertLevel.DANGER)));
    }

    @Test
    public void aSideThatIsNotWatchedIsHatchedAndSaysSo() {
        Notes n = draw(540, 487, state(live(Place.REAR, none), dark(Place.LEFT), live(Place.RIGHT, null)));
        assertEquals(1, n.glows);
        assertEquals("no camera, no picture, nobody looks at it: all the same", 3, n.hatched);
        for (Place p : new Place[]{Place.FRONT, Place.LEFT, Place.RIGHT}) assertTrue(n.texts.contains(p + ": Not watched"));
        assertFalse(n.texts.contains("REAR: Not watched"));
        n = draw(540, 487, state(dark(Place.TOP)));
        assertEquals(0, n.glows);
        assertEquals("the view from above was for all sides", 4, n.hatched);
        n = draw(540, 487, CarState.still(CarState.Say.NOTHING));
        assertEquals(0, n.glows);
        assertTrue("the still picture says nothing", n.texts.isEmpty());
    }

    @Test
    public void theOtherSidesStayAsTheyAre() {
        Scene s = add(new Scene(), 1, Kind.PERSON, 0.4f, 0.3f, 0.6f, 0.9f);
        Notes n = draw(914, 514, state(dark(Place.FRONT), live(Place.LEFT, s), live(Place.RIGHT, s), live(Place.REAR, none)));
        assertEquals(3, n.glows);
        assertEquals(2, Collections.frequency(n.texts, "a person"));
    }

    @Test
    public void anUnwatchedSideIsSaidOnEverySize() {
        for (int[] z : new int[][]{{256, 487}, {256, 423}, {540, 423}, {240, 160}, {320, 180}, {914, 514}}) {
            for (Place p : CarState.SIDES) {
                CarState.Camera[] all = new CarState.Camera[4];
                for (Place q : CarState.SIDES) all[q.ordinal()] = q == p ? dark(q) : live(q, none);
                Notes n = draw(z[0], z[1], state(all));
                String said = String.join(" ", n.texts).toUpperCase(Locale.ROOT);
                assertTrue(z[0] + " " + p + ": " + said, said.contains("NOT WATCHED"));
                assertEquals(1, n.hatched);
            }
        }
    }

    @Test
    public void startingAndPartlyHaveTheirOwnWords() {
        CarState.Camera starting = new CarState.Camera("cam:1", Place.LEFT, false, Watch.STARTING, null, AlertLevel.NONE, false);
        Notes n = draw(540, 423, state(starting, live(Place.REAR, none), dark(Place.REAR)));
        assertTrue(n.texts.contains("LEFT: Starting"));
        assertTrue(n.texts.contains("REAR: Partly watched"));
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

    @Test
    public void aLostViewFromAboveIsSaidAlsoWhenEachSideHasACamera() {
        CarState.Camera[] four = {live(Place.FRONT, none), live(Place.REAR, none), live(Place.LEFT, none), live(Place.RIGHT, none)};
        for (int[] z : new int[][]{{256, 487}, {256, 423}, {540, 423}, {240, 160}}) {
            assertFalse(String.join(" ", draw(z[0], z[1], state(four)).texts).contains("Not watched"));
            CarState.Camera[] all = Arrays.copyOf(four, 5);
            all[4] = dark(Place.TOP);
            String said = String.join(" ", draw(z[0], z[1], state(all)).texts);
            assertTrue(said, said.contains("TOP: Not watched"));
        }
    }

    @Test
    public void whatHasNoRoomIsCounted() {
        Scene s = new Scene();
        for (int i = 0; i < 5; i++) add(s, i, Kind.PERSON, i * 0.2f, 0.3f, i * 0.2f + 0.1f, 0.6f);
        assertTrue(draw(256, 487, state(live(Place.REAR, s))).texts.contains("+2"));
        assertTrue(draw(240, 160, state(live(Place.REAR, s))).texts.contains("+3"));
        s.count = 3;
        assertFalse(draw(256, 487, state(live(Place.REAR, s))).texts.contains("+0"));
    }

    @Test
    public void somethingMoved() {
        CarState s = state(live(Place.REAR, none, AlertLevel.NOTICE, true));
        Notes n = draw(540, 487, s);
        assertEquals(Collections.singletonList(Marks.color(AlertLevel.NOTICE)), n.edges);
        assertTrue("one figure", n.strokes.containsKey(Shape.MOVED_SPOT) && n.symbols.isEmpty());
        n = draw(240, 160, s);
        assertTrue("or one symbol", !n.strokes.containsKey(Shape.MOVED_SPOT) && n.symbols.equals(Collections.singletonList(Symbols.MOVED)));
        n = draw(540, 487, state(live(Place.REAR, none)));
        assertTrue(n.edges.isEmpty() && !n.strokes.containsKey(Shape.MOVED_SPOT));
    }

    @Test
    public void aWarningAndADangerColourTheSide() {
        for (AlertLevel l : new AlertLevel[]{AlertLevel.WARNING, AlertLevel.DANGER}) {
            List<Integer> one = Collections.singletonList(Marks.color(l));
            assertEquals(one, draw(540, 487, state(live(Place.LEFT, none, l, false))).edges);
            assertEquals("around everything", one, draw(540, 487, state(live(Place.TOP, none, l, false))).edges);
            CarState.Camera lost = new CarState.Camera("cam:1", Place.REAR, false, Watch.NOT, null, l, false);
            Notes n = draw(540, 487, state(lost));
            assertEquals("a lost camera too, but it does not glow", one, n.edges);
            assertEquals(0, n.glows);
        }
    }

    /** Else the figure would stand on half of the words. */
    @Test
    public void onASideThatIsTooSlowTheFigureOfTheAlertStandsInsteadOfTheWords() {
        Scene s = add(new Scene(), 1, Kind.PERSON, 0.2f, 0.3f, 0.4f, 0.9f);
        for (AlertLevel l : new AlertLevel[]{AlertLevel.NONE, AlertLevel.WARNING}) {
            s.levels[0] = l;
            Notes n = draw(540, 487, state(new CarState.Camera("rec:right", Place.RIGHT, true, Watch.NOT, s, true, l, false)));
            assertEquals("all sides are dark", 4, n.hatched);
            assertEquals(l == AlertLevel.NONE, n.texts.contains("RIGHT: Not watched"));
            assertTrue(n.texts.contains("LEFT: Not watched"));
        }
    }

    @Test
    public void anAlertColoursTheOutlineOfItsFigureOnly() {
        for (AlertLevel l : AlertLevel.values()) {
            Scene s = add(new Scene(), 1, Kind.PERSON, 0.2f, 0.3f, 0.3f, 0.8f);
            s.levels[0] = l;
            add(s, 2, Kind.CAR, 0.6f, 0.3f, 0.9f, 0.8f);
            Notes n = draw(540, 423, state(live(Place.REAR, s, l, false)));
            boolean alert = l != AlertLevel.NONE;
            int line = l == AlertLevel.NOTICE ? Marks.color(l) : Coat.INK;
            assertEquals(l.name(), alert, n.strokes.containsKey(Shape.PERSON) && n.strokes.get(Shape.PERSON).contains(line));
            assertFalse(alert && n.strokes.get(Shape.SEDAN).contains(line));
            assertTrue("no second sign", n.symbols.isEmpty());
        }
    }

    @Test
    public void theAlertOrTheFixedSentenceIsAlwaysThere() {
        CarState.Say say = Cars.alert(AlertLevel.WARNING, "Careful: Something moved near the car, rear", "Something moved near the car, rear");
        for (int[] z : StageTest.SIZES) {
            if (z[0] < 200 || z[1] < 160) continue;
            CarState alert = new CarState(Collections.singletonList(live(Place.REAR, null, AlertLevel.WARNING, true)), say);
            String all = String.join(" ", draw(z[0], z[1], alert).texts);
            assertTrue(all, all.contains("Something moved") && !all.contains("miss things"));
            all = String.join(" ", draw(z[0], z[1], state(live(Place.REAR, none))).texts);
            assertTrue(all, all.contains("can miss"));
        }
    }

    @Test
    public void theMessageWhileRadarIsStopped() {
        Notes n = draw(540, 487, CarState.still(Cars.message("Radar is stopped", "Nothing is watched now")));
        assertEquals(Arrays.asList("Radar is stopped", "Nothing is watched now"), n.texts);
        assertEquals(0, n.glows);
        assertEquals("stopped by the driver: no warning", 0, n.signs);
    }

    @Test
    public void withoutAnyPictureOneSignStandsAlone() {
        List<CarState.Camera> dark = Arrays.asList(dark(Place.FRONT), dark(Place.REAR), dark(Place.LEFT), dark(Place.RIGHT));
        CarState all = new CarState(dark, Cars.message("Radar has no pictures", "Put the stick in"));
        for (int[] z : new int[][]{{256, 487}, {540, 423}, {240, 160}, {320, 180}, {914, 514}}) {
            Notes n = draw(z[0], z[1], all);
            assertTrue(n.texts.toString(), String.join(" ", n.texts).startsWith("Radar has no pictures Put the"));
            assertEquals(1, n.signs);
            assertTrue(n.colors.contains(Marks.color(AlertLevel.WARNING)));
        }
        assertFalse("the ground is drawn again without the words", all.looksLike(new CarState(dark, CarState.Say.NOTHING)));
        List<CarState.Camera> one = Arrays.asList(live(Place.REAR, none), dark(Place.LEFT));
        Notes n = draw(540, 423, new CarState(one, Cars.message("Radar has no pictures", "")));
        assertTrue("one picture is live", n.signs == 0 && n.texts.contains("LEFT: Not watched"));
    }

    @Test
    public void everyKindIsOneFigureOrOneSymbol() {
        for (Kind k : Kind.values()) {
            Scene s = add(new Scene(), 1, k, 0.4f, 0.3f, 0.6f, 0.6f);
            boolean sign = k.group == Kind.Group.SIGN;
            Notes big = draw(540, 487, state(live(Place.REAR, s)));
            assertTrue(k + " has no second sign", big.symbols.isEmpty());
            // The own car has wheels and lights as lines, but no outline of its body.
            Set<Shape> outlines = new HashSet<>(big.strokes.keySet());
            outlines.removeAll(Arrays.asList(Shape.CAR_WHEELS, Shape.CAR_FRONT_LIGHTS, Shape.CAR_REAR_LIGHTS));
            assertEquals(k.name(), sign, outlines.isEmpty());
            assertEquals(sign ? Collections.emptyList() : Collections.singletonList(k.ordinal()), draw(240, 160, state(live(Place.REAR, s))).symbols);
        }
    }

    @Test
    public void aWordStandsAtANearThingOnly() {
        Scene far = add(new Scene(), 1, Kind.CAR, 0.45f, 0.35f, 0.5f, 0.4f);
        Scene near = add(new Scene(), 1, Kind.CAR, 0.3f, 0.3f, 0.7f, 0.8f);
        assertFalse(draw(540, 423, state(live(Place.LEFT, far))).texts.contains("a car"));
        assertTrue(draw(540, 423, state(live(Place.LEFT, near))).texts.contains("a car"));
        assertFalse("the symbol is enough", draw(240, 160, state(live(Place.LEFT, near))).texts.contains("a car"));
    }

    // --- With places in metres

    @Test
    public void nothingWarnsWithoutAnAlertInMetres() {
        for (Kind k : Kind.values()) {
            Metres m = new Metres();
            m.add(k, 0, 6, Lane.OWN);
            m.add(k, 3.4, 9, Lane.RIGHT).way = Way.ONCOMING;
            m.add(k, -2, -6, Lane.UNCLEAR).exact = false;
            for (int[] z : new int[][]{{540, 423}, {240, 160}}) {
                for (int c : draw(z[0], z[1], m.state()).colors) assertFalse(k + " " + Integer.toHexString(c), warns(c));
            }
        }
    }

    @Test
    public void anUnclearLaneHasAQuestionMark() {
        Metres m = new Metres();
        m.stands = false;
        m.add(Kind.CAR, 0, 8, Lane.OWN);
        assertFalse(draw(540, 423, m.state()).texts.contains("?"));
        m.add(Kind.MOTORCYCLE, 1.9, 6, Lane.UNCLEAR);
        assertFalse("only when it stays unclear", draw(540, 423, m.state()).texts.contains("?"));
        for (int[] z : new int[][]{{540, 423}, {256, 487}}) {
            assertEquals(1, Collections.frequency(after(1500, z[0], z[1], m).texts, "?"));
            m.stands = true;
            assertFalse("in a queue it helps nobody", after(1500, z[0], z[1], m).texts.contains("?"));
            m.stands = false;
        }
    }

    @Test
    public void theArrowIsOnlyAtAnOncomingVehicle() {
        Metres m = new Metres();
        AroundThing t = m.add(Kind.CAR, 3.4, 9, Lane.RIGHT);
        for (int[] z : new int[][]{{540, 423}, {1096, 540}, {240, 160}}) {
            t.way = Way.SAME;
            int before = draw(z[0], z[1], m.state()).areas;
            t.way = Way.ONCOMING;
            assertEquals(before + 1, draw(z[0], z[1], m.state()).areas);
        }
    }

    @Test
    public void inMetresTooASideThatIsNotWatchedSaysSo() {
        Metres m = new Metres();
        List<CarState.Camera> all = new ArrayList<>(m.state().cameras);
        all.set(2, dark(Place.LEFT));
        for (int[] z : new int[][]{{540, 423}, {256, 487}, {1096, 540}, {320, 180}, {240, 160}}) {
            Notes n = draw(z[0], z[1], new CarState(all, CarState.Say.NOTHING, null, m, 0));
            assertEquals(1, n.hatched);
            assertTrue(z[0] + "", String.join(" ", n.texts).toUpperCase(Locale.ROOT).contains("NOT WATCHED"));
            assertTrue("Radar can miss things", n.texts.contains("Radar can miss things. Look yourself.") || n.texts.contains("It can miss things"));
        }
    }
}
