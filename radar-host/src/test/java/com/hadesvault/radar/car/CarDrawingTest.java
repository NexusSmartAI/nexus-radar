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

import com.hadesvault.radar.Symbols;
import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.car.Turn;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** What is drawn, and above all what is not. */
public class CarDrawingTest {
    private static final CarDrawing.Texts TEXTS =
            new CarDrawing.Texts("No picture", "Not watched", "Something moved", "Recognised, experimental", "Top view");
    private final Scene none = new Scene();

    /** Writes down what a surface would show. A letter is half as wide as it is high. */
    private static final class Notes implements Pen {
        final List<String> texts = new ArrayList<>();
        final List<Integer> symbols = new ArrayList<>();
        /** Texts and symbols in their order. */
        final List<String> order = new ArrayList<>();
        int glows;
        int hatched;
        int amberEdges;
        int redEdges;
        /** Left edge of each arrow of the turn signal. */
        final List<Float> arrows = new ArrayList<>();
        private final float[] offsets = new float[8];
        private final float[] scales = {1, 0, 0, 0, 0, 0, 0, 0};
        private int depth;
        private int width;
        private int height;
        float least = Float.MAX_VALUE;

        @Override
        public void push(float x, float y, float scale, boolean quarter) {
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
        }

        @Override
        public void stroke(Shape s, int color, float width) {
        }

        @Override
        public void circle(float x, float y, float r, int color, float width) {
        }

        @Override
        public void box(float l, float t, float r, float b, float round, int color, float width, boolean dashed) {
        }

        @Override
        public void area(float[] corners, int color, float width) {
            if (width >= 5 && color == 0xFFFFB84D) amberEdges++;
            if (width >= 5 && color == 0xFFFF5449) redEdges++;
            if (color == CarDrawing.SIGNAL) arrows.add(corners[0]);
        }

        @Override
        public void glow(float[] corners, float x, float y, float radius, int near, int far) {
            glows++;
        }

        @Override
        public void hatch(float[] corners, float gap, int color, float width) {
            hatched++;
        }

        @Override
        public void lane(float x, float top, float bottom, int color, float width) {
        }

        @Override
        public void text(String s, float left, float mid, float size, int color) {
            texts.add(s);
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
        Notes n = new Notes();
        n.width = w;
        n.height = h;
        Stage stage = new Stage(w, h, 18, true);
        Things things = new Things();
        things.update(state, stage, 0);
        CarDrawing d = new CarDrawing(TEXTS);
        d.ground(n, stage, state);
        d.live(n, stage, state, things);
        assertEquals("every push has its pop", 0, n.depth);
        assertTrue("texts of " + n.least, n.texts.isEmpty() || n.least > 17.9f);
        return n;
    }

    @Test
    public void nothingGlowsWithoutALivePicture() {
        Notes n = draw(540, 487, state(live(Place.REAR, none), dark(Place.LEFT)));
        assertEquals(1, n.glows);
        assertEquals(1, n.hatched);
        assertTrue(n.texts.contains("No picture"));
        assertTrue(n.texts.contains("Taken away"));
        assertEquals("front and right", 2, Collections.frequency(n.texts, "Not watched"));
        n = draw(540, 487, state(dark(Place.TOP)));
        assertEquals(0, n.glows);
        assertEquals("the view from above was for all sides", 4, n.hatched);
        n = draw(540, 487, CarState.still(CarState.Say.NOTHING));
        assertEquals(0, n.glows);
        assertTrue("the still picture says nothing", n.texts.isEmpty());
    }

    @Test
    public void onlyAKnownSideOfTheTurnSignalIsShown() {
        Stage stage = new Stage(540, 487, 18, true);
        for (Turn t : Turn.values()) {
            CarState s = new CarState(Collections.singletonList(live(Place.REAR, none)), CarState.Say.NOTHING, t);
            Notes lit = new Notes();
            CarDrawing.signal(lit, stage, s, 1000);
            Notes unlit = new Notes();
            CarDrawing.signal(unlit, stage, s, 1500);
            assertTrue("it blinks", unlit.arrows.isEmpty());
            assertEquals(0, lit.depth);
            boolean known = t == Turn.LEFT || t == Turn.RIGHT;
            assertEquals(t.name(), known ? 1 : 0, lit.arrows.size());
            if (known) assertEquals(t == Turn.LEFT, lit.arrows.get(0) < 0);
            assertTrue("the cones do not change", s.looksLike(state(live(Place.REAR, none))));
        }
    }

    @Test
    public void theReasonForAMissingPictureIsNeverLeftOut() {
        for (String why : new String[]{"Taken away", "Not found", "Screen in use", "Not possible", "Open Radar", "Not shown", "Too many"}) {
            for (int[] z : new int[][]{{256, 487}, {256, 423}, {540, 423}}) {
                for (Place p : CarState.SIDES) {
                    CarState.Camera c = new CarState.Camera("cam:1", p, false, why, null, AlertLevel.NONE, false);
                    String all = String.join(" ", draw(z[0], z[1], state(c)).texts);
                    assertTrue(p + " " + all, all.contains("No picture") && all.contains(why));
                }
            }
        }
    }

    @Test
    public void aLostViewFromAboveIsSaidAlsoWhenEachSideHasACamera() {
        CarState.Camera[] four = {live(Place.FRONT, none), live(Place.REAR, none), live(Place.LEFT, none), live(Place.RIGHT, none)};
        for (int[] z : new int[][]{{256, 487}, {256, 423}, {540, 423}, {240, 160}}) {
            assertFalse(String.join(" ", draw(z[0], z[1], state(four)).texts).contains("No picture"));
            CarState.Camera[] all = Arrays.copyOf(four, 5);
            all[4] = dark(Place.TOP);
            String said = String.join(" ", draw(z[0], z[1], state(all)).texts);
            assertTrue(said, said.contains("Top view No picture"));
            assertTrue(said, z[1] < 200 || said.contains("Taken away"));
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
    public void theNoteDuringAnAlertLiesBelowWhatWasFound() {
        Scene far = add(new Scene(), 1, Kind.PERSON, 0.45f, 0.3f, 0.5f, 0.38f);
        CarState.Say say = Cars.alert(AlertLevel.WARNING, "Careful: Person, front", "Person, front", 0, "Rear: Too slow");
        for (int[] z : new int[][]{{540, 423}, {256, 487}, {240, 160}}) {
            Notes n = draw(z[0], z[1], new CarState(Arrays.asList(live(Place.FRONT, far, AlertLevel.WARNING, false),
                    live(Place.REAR, null)), say));
            assertTrue(n.order.toString(), n.order.indexOf("Rear: Too slow") >= 0);
            assertTrue(n.order.indexOf("Rear: Too slow") < n.order.indexOf("symbol 0"));
        }
    }

    @Test
    public void somethingMoved() {
        Notes n = draw(540, 487, state(live(Place.REAR, none, AlertLevel.NOTICE, true)));
        assertEquals(1, n.amberEdges);
        assertEquals(Collections.singletonList(Symbols.MOVED), n.symbols);
        n = draw(540, 487, state(live(Place.REAR, none)));
        assertEquals(0, n.amberEdges);
        assertTrue(n.symbols.isEmpty());
    }

    @Test
    public void aWarningAndADangerColourTheSide() {
        assertEquals(1, draw(540, 487, state(live(Place.LEFT, none, AlertLevel.WARNING, false))).amberEdges);
        assertEquals(1, draw(540, 487, state(live(Place.LEFT, none, AlertLevel.DANGER, false))).redEdges);
        assertEquals("around everything", 1, draw(540, 487, state(live(Place.TOP, none, AlertLevel.DANGER, false))).redEdges);
        CarState.Camera lost = new CarState.Camera("cam:1", Place.REAR, false, "", null, AlertLevel.WARNING, false);
        Notes n = draw(540, 487, state(lost));
        assertEquals("a lost camera too, but it does not glow", 1, n.amberEdges);
        assertEquals(0, n.glows);
    }

    @Test
    public void theAlertAndTheNoteAreAlwaysThere() {
        CarState.Say both = Cars.alert(AlertLevel.WARNING, "Careful: Something moved near the car, rear",
                "Something moved near the car, rear", Symbols.MOVED, "Detection is starting");
        List<CarState.Camera> cameras = Collections.singletonList(live(Place.REAR, null, AlertLevel.WARNING, true));
        for (int[] z : StageTest.SIZES) {
            if (z[0] < 200 || z[1] < 160) continue;
            String all = String.join(" ", draw(z[0], z[1], new CarState(cameras, both)).texts);
            assertTrue(all, all.contains("Something moved") && all.contains("Detection"));
            CarState.Say note = Cars.alert(AlertLevel.NONE, "", "", Symbols.NONE, "Detection is starting");
            all = String.join(" ", draw(z[0], z[1], new CarState(cameras, note)).texts);
            assertTrue(all, all.contains("Detection is"));
        }
    }

    @Test
    public void theLegendOnlyWhereItHasRoom() {
        assertTrue(draw(540, 487, state(live(Place.REAR, none))).texts.contains("Recognised, experimental"));
        assertFalse(draw(256, 487, state(live(Place.REAR, none))).texts.contains("Recognised, experimental"));
        CarState.Say alert = Cars.alert(AlertLevel.DANGER, "Danger: Person, rear", "Person, rear", 0, "");
        assertFalse(draw(540, 487, new CarState(Collections.singletonList(live(Place.REAR, none)), alert)).texts
                .contains("Recognised, experimental"));
    }

    @Test
    public void theMessageWithoutAnyPicture() {
        Notes n = draw(540, 487, CarState.still(Cars.message("Radar is stopped", "Nothing is watched now")));
        assertEquals(Arrays.asList("Radar is stopped", "Nothing is watched now"), n.texts);
        assertEquals(0, n.glows);
    }

    @Test
    public void oneSentenceForAllSidesStandsAlone() {
        List<CarState.Camera> dark = Arrays.asList(Cars.dark(Place.FRONT), Cars.dark(Place.REAR), Cars.dark(Place.LEFT), Cars.dark(Place.RIGHT));
        CarState all = new CarState(dark, Cars.message("Put the stick in", "No live picture"));
        assertEquals(Arrays.asList("Put the stick in", "No live picture"), draw(540, 423, all).texts);
        assertFalse("the ground is drawn again without the words", all.looksLike(new CarState(dark, CarState.Say.NOTHING)));
        assertTrue("without it each side says it", draw(540, 423, new CarState(dark, CarState.Say.NOTHING)).texts.contains("Taken away"));
        List<CarState.Camera> one = Arrays.asList(live(Place.REAR, none), Cars.dark(Place.LEFT));
        assertTrue("one picture is live", draw(540, 423, new CarState(one, Cars.message("Put the stick in", ""))).texts.contains("Taken away"));
    }

    @Test
    public void everyKindHasAFigureAndItsSymbol() {
        for (Kind k : Kind.values()) {
            Scene s = add(new Scene(), 1, k, 0.4f, 0.3f, 0.6f, 0.6f);
            for (int[] z : new int[][]{{540, 487}, {240, 160}}) {
                assertEquals(k.group == Kind.Group.SIGN ? Collections.emptyList() : Collections.singletonList(k.ordinal()), draw(z[0], z[1], state(live(Place.REAR, s))).symbols);
            }
        }
    }
}
