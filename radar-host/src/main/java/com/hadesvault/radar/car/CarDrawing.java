/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.Marks;
import com.hadesvault.radar.Symbols;
import com.hadesvault.radar.Watch;
import com.hadesvault.radar.core.around.Lane;
import com.hadesvault.radar.core.car.Turn;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

/**
 * Draws the car from above in the middle of what its cameras see, always dark. Two layers: {@link #ground} changes only with
 * the state of the cameras, so it can be kept as a picture; {@link #live} is drawn each time and needs no new memory while
 * the words stay the same. At rest all is blue and grey; yellow and red mean an alert, and nothing else. A side that is not
 * watched is hatched and says so, because it must never look like a side where nothing was found. No Android classes.
 */
final class CarDrawing {
    /** The few fixed words. */
    static final class Texts {
        /** "Front: not watched", by the order of Watch and of Place. Null for a watched side. */
        final String[][] sides;
        /** The same without the side, by the order of Watch. */
        final String[] brief;
        /** By the order of Kind. */
        final String[] kinds;
        /** Radar can miss things. It stands there whenever there is no alert. */
        final String aid;
        final String aidBrief;
        final String moved;

        Texts(String[][] sides, String[] brief, String[] kinds, String aid, String aidBrief, String moved) {
            this.sides = sides;
            this.brief = brief;
            this.kinds = kinds;
            this.aid = aid;
            this.aidBrief = aidBrief;
            this.moved = moved;
        }
    }

    // See FigureTest for the contrast of each.
    static final int GROUND = 0xFF0B1015;
    static final int TEXT = 0xFFF1F5F8;
    static final int DIM = 0xFFB9C6D2;
    static final int PLATE = 0xE6141B22;
    /** Of the own car, the only warm colour of the drawing. */
    static final int OWN = 0xFFF6EAD8;
    /** Outlines of what is not watched. */
    static final int OFF = 0xFF7C8D9D;
    private static final int HATCH = 0x997C8D9D;
    private static final int LANE = 0xFF33414E;
    /** With places in metres: the own lane, its lines, and the light of the watched sides, which lies over it. */
    static final int ROAD = 0xFF2B3C4C;
    private static final int ROAD_LINE = 0xFF7B8FA2;
    private static final int NEAR_ROAD = 0x4A4F6E8A, FAR_ROAD = 0x1C4F6E8A;
    /** Under a thing whose lane is not clear, over all the ground where it can be. */
    private static final int DOUBT = 0x3DC3D2DF;
    static final int ARROW = 0xFFF1F5F8;
    private final float[] arrow = new float[6];
    private static final int LENS = 0xFFA9C0D4;
    private static final int WHEEL = 0xFF000000;
    private static final int WHITE = 0xFFFFFFFF;
    /** Of the turn signal. Not yellow, which warns, and not green, which would look like "go". */
    static final int SIGNAL = 0xFF1F6FB5;
    private static final int SIGNAL_MS = 500;
    /** On the bonnet of the own car, so that it covers nothing that was found. */
    private static final float[] SIGNAL_LEFT = {-44, -78, -12, -98, -12, -58};
    private static final float[] SIGNAL_RIGHT = {44, -78, 12, -98, 12, -58};
    /** The light of a watched side, the same for all four: near the lens and at the far side. */
    static final int NEAR = 0xCC4F6E8A;
    private static final int FAR = 0x2E4F6E8A;
    /** Edge of a side where something moved, in units. */
    private static final float MOVED_WIDTH = 7;

    private final Texts texts;
    private final Words alert = new Words();
    private final Words second = new Words();
    private final Words message = new Words();
    private final Tags tags = new Tags();

    CarDrawing(Texts texts) {
        this.texts = texts;
    }

    // --- The ground, the cones and the own car

    void ground(Pen p, Stage s, CarState state) {
        p.push(s.x, s.y, s.unit, 0);
        p.box(s.left, s.top, s.right, s.end, 0, GROUND, 0);
        if (s.along != null) {
            p.box(-Stage.HALF, s.top, Stage.HALF, s.bottom, 0, ROAD, 0);
        } else {
            p.lane(-Stage.LANE, s.top, s.bottom, LANE, 6);
            p.lane(Stage.LANE, s.top, s.bottom, LANE, 6);
        }
        around(p, s, state.around);
        for (Place side : CarState.SIDES) cone(p, s, state, side);
        if (s.along != null) {
            float wide = Math.max(7, 2 / s.unit);
            p.lane(-Stage.HALF, s.top, s.bottom, ROAD_LINE, wide);
            p.lane(Stage.HALF, s.top, s.bottom, ROAD_LINE, wide);
        }
        // The coloured edges last, so that no other cone covers them.
        for (Place side : CarState.SIDES) edge(p, s.edge(side), state.side(side));
        p.push(0, 0, Stage.CAR, 0);
        car(p);
        p.pop();
        for (Place side : CarState.SIDES) {
            if (state.still || state.side(side).camera) {
                lens(p, s, Stage.lensX(side), Stage.lensY(side), !state.still && state.side(side).watch.watched());
            }
        }
        if (state.around.camera) lens(p, s, 0, 20, state.around.watch.watched());
        // Else the sentence in the middle would cover half of these words.
        if (!state.still && !state.silent()) {
            for (Place side : CarState.SIDES) sideWords(p, s, state, side);
            aboveWords(p, s, state);
        }
        p.pop();
    }

    private void around(Pen p, Stage s, CarState.Side side) {
        if (!side.camera || !side.watch.watched()) return;
        float[] all = {s.left, s.top, s.right, s.top, s.right, s.bottom, s.left, s.bottom};
        glow(p, all, 0, 0, Math.min(s.along == null ? 420 : 640, Math.max(s.right, s.bottom) * 1.05f), side, s.along != null);
        float in = 6;
        edge(p, new float[]{s.left + in, s.top + in, s.right - in, s.top + in, s.right - in, s.bottom - in, s.left + in,
                s.bottom - in}, side);
    }

    private void cone(Pen p, Stage s, CarState state, Place place) {
        CarState.Side side = state.side(place);
        float[] c = s.cone(place);
        if (state.still) {
            p.area(c, 0x264F6E8A, 0);
            p.area(c, 0x997C8D9D, 3);
        } else if (!side.watch.watched()) {
            p.hatch(c, 24, HATCH, 3);
            p.area(c, OFF, Math.max(3, 1.5f / s.unit));
        } else if (side.camera) {
            glow(p, c, c[0], c[1], s.depth(place) * 1.3f, side, s.along != null);
        } // Else the light of the view from above is there already.
    }

    private static void glow(Pen p, float[] c, float x, float y, float radius, CarState.Side side, boolean road) {
        int near = road ? NEAR_ROAD : NEAR;
        int far = road ? FAR_ROAD : FAR;
        // Not so strong that the figures and their coloured outlines get lost in it.
        if (side.level.compareTo(AlertLevel.WARNING) >= 0) {
            int color = Marks.color(side.level) & 0xFFFFFF;
            near = 0x80000000 | color;
            far = (side.level == AlertLevel.DANGER ? 0x40000000 : 0x26000000) | color;
        } else if (side.watch == Watch.PARTLY) {
            near = weaker(near);
            far = weaker(far);
        }
        p.glow(c, x, y, radius, near, far);
    }

    private static int weaker(int color) {
        return (color >>> 24) / 2 << 24 | color & 0xFFFFFF;
    }

    /** The level shows in the colour and in the width. Also at a side that is not watched: its picture can be lost. */
    private static void edge(Pen p, float[] c, CarState.Side side) {
        if (side.level.compareTo(AlertLevel.WARNING) >= 0) {
            p.area(c, Marks.color(side.level), side.level == AlertLevel.DANGER ? 14 : 10);
        } else if (side.moved) {
            p.area(c, Marks.color(AlertLevel.NOTICE), MOVED_WIDTH);
        }
    }

    private static void lens(Pen p, Stage s, float x, float y, boolean on) {
        float r = Math.max(9.5f, 4 / s.unit);
        p.circle(x, y, r, GROUND, 0);
        p.circle(x, y, r, on ? LENS : OFF, Math.max(5, 2 / s.unit));
    }

    /** That this side is not watched, or only partly. A side without a word is watched. */
    private void sideWords(Pen p, Stage s, CarState state, Place place) {
        Watch watch = state.side(place).watch;
        if (watch == Watch.YES) return;
        boolean aside = Stage.aside(place);
        float x = s.middleX(place);
        // Before and behind the car the words can be as wide as the picture.
        float room = aside ? 2 * Math.min(s.right - Math.abs(x), Math.abs(x) - Stage.CAR_SIDE) - 8 : 2 * s.right - 16;
        if (s.along != null) room -= s.least * 0.7f;
        words(p, s, x, s.middleY(place), room, watch, place);
    }

    /** Each side has a camera of its own, so none of them says that the view from above is missing. It stands on the car. */
    private void aboveWords(Pen p, Stage s, CarState state) {
        if (!state.around.camera || state.around.watch == Watch.YES) return;
        for (Place side : CarState.SIDES) if (!state.side(side).camera) return;
        // On a very small car the words reach over its sides.
        words(p, s, 0, 0, Math.max(2 * Stage.CAR_SIDE - 12, 5.4f * s.least), state.around.watch, Place.TOP);
    }

    /** Needs memory, so only for the ground. */
    private void words(Pen p, Stage s, float x, float y, float room, Watch watch, Place place) {
        String text = texts.sides[watch.ordinal()][place.ordinal()];
        Words w = new Words();
        // Which side it is shows also where the words stand, but not for the view from above.
        String brief = place == Place.TOP ? text : texts.brief[watch.ordinal()];
        w.fit(p, text, brief, room, Math.max(s.least, s.text * 0.85f), s.least, 2);
        float pad = s.least * 0.35f;
        p.box(x - w.width / 2 - pad, y - w.height() / 2 - pad / 2, x + w.width / 2 + pad, y + w.height() / 2 + pad / 2, pad,
                GROUND, 0);
        w.draw(p, x, y, TEXT);
    }

    /** A small arrow blinks on the own car while the side of its turn signal is surely known. It says nothing about that side. */
    static void signal(Pen p, Stage s, CarState state, long now) {
        if (state.turn != Turn.LEFT && state.turn != Turn.RIGHT || now / SIGNAL_MS % 2 != 0) return;
        p.push(s.x, s.y, s.unit * Stage.CAR, 0);
        p.area(state.turn == Turn.LEFT ? SIGNAL_LEFT : SIGNAL_RIGHT, SIGNAL, 0);
        p.pop();
    }

    // --- What was found, and the words

    void live(Pen p, Stage s, CarState state, Things things) {
        p.push(s.x, s.y, s.unit, 0);
        for (int i = 0; i < things.count; i++) if (things.all[i].lane == Lane.UNCLEAR) doubt(p, s, things.all[i]);
        // The most urgent last, so that nothing covers it.
        for (AlertLevel level : LEVELS) {
            for (int i = 0; i < things.count; i++) {
                if (things.all[i].level == level) thing(p, s, things.all[i]);
            }
        }
        if (things.moved) moved(p, s, things);
        tags.place(p, s, state, things, texts.kinds);
        for (int i = 0; i < tags.count; i++) {
            p.box(tags.left[i], tags.top[i], tags.left[i] + tags.width[i], tags.top[i] + tags.height, tags.pad, PLATE, 0);
            p.text(tags.text[i], tags.left[i] + tags.pad, tags.top[i] + tags.height / 2, tags.size, TEXT);
        }
        for (Place place : PLACES) {
            int more = things.more[place.ordinal()];
            if (more > 0) more(p, s, more, things.moreX[place.ordinal()], things.moreY[place.ordinal()]);
        }
        if (s.end > s.bottom) band(p, s, state);
        if (state.silent()) message(p, s, state);
        p.pop();
    }

    private static final AlertLevel[] LEVELS = AlertLevel.values();
    private static final Place[] PLACES = Place.values();
    /** Ready, because drawing must not need memory. */
    private static final String[] MORE = new String[100];

    static {
        for (int i = 0; i < MORE.length; i++) MORE[i] = "+" + i;
    }

    /** So many more were recognised at this place than are drawn. */
    private static void more(Pen p, Stage s, int count, float left, float top) {
        String text = MORE[Math.min(count, MORE.length - 1)];
        float side = Things.moreSize(s);
        p.box(left, top, left + side, top + side, side * 0.16f, PLATE, 0);
        p.text(text, left + (side - p.textWidth(text, s.least)) / 2, top + side / 2, s.least, TEXT);
    }

    /** One figure, or on a very small surface one symbol. */
    private void thing(Pen p, Stage s, Things.Thing t) {
        if (t.arrow) arrow(p, s, t);
        if (s.little) {
            float left = t.x - s.plate / 2;
            float top = t.y + t.shift - s.plate / 2;
            sign(p, s, t.kind.ordinal(), left, top, t.level);
            if (t.tone < 1) p.box(left, top, left + s.plate, top + s.plate, s.plate * 0.16f, veil(t.tone), 0);
            return;
        }
        p.push(t.x, t.y + t.shift, t.scale, t.turn);
        t.figure.draw(p, t.level, t.scale, t.tone, t.soft);
        p.pop();
    }

    /** What is not in the own lane is paler, and so is what nobody sees any more. */
    private static int veil(float tone) {
        return Math.round((1 - tone) * 230) << 24 | GROUND & 0xFFFFFF;
    }

    /** It can be in the own lane or beside it. */
    private static void doubt(Pen p, Stage s, Things.Thing t) {
        float w = t.halfW + (s.little ? 34 : s.least * 0.62f);
        float h = Math.max(t.halfH - Things.PAD, s.least * 0.6f);
        p.box(t.x - w, t.y - h, t.x + w, t.y + h, Math.min(w, h) * 0.6f, DOUBT, 0);
        // On the side away from the own car.
        if (!s.little) p.text("?", t.x + (t.x < 0 ? -w + s.least * 0.12f : t.halfW - s.least * 0.08f), t.y, s.least, TEXT);
    }

    /** Before its front, which looks down: it comes. */
    private void arrow(Pen p, Stage s, Things.Thing t) {
        float size = Placed.arrow(s);
        float half = Math.min(t.halfW * 0.7f, size * 0.95f);
        float top = t.y + t.halfH - (s.little ? 4 : Things.PAD) - size * 0.85f;
        arrow[0] = t.x - half;
        arrow[2] = t.x + half;
        arrow[1] = arrow[3] = top;
        arrow[4] = t.x;
        arrow[5] = top + size * 0.75f;
        p.area(arrow, t.tone < 1 ? Figure.mix(GROUND, ARROW, Math.max(0.7f, t.tone)) : ARROW, 0);
    }

    private static void moved(Pen p, Stage s, Things things) {
        if (s.little) {
            sign(p, s, Symbols.MOVED, things.movedX, things.movedY, AlertLevel.NOTICE);
            return;
        }
        float half = Things.movedSize(s) / 2;
        float scale = Figure.MOVED.scale;
        p.push(things.movedX + half, things.movedY + half, scale, 0);
        Figure.MOVED.draw(p, AlertLevel.NOTICE, scale);
        p.pop();
    }

    private static void sign(Pen p, Stage s, int symbol, float left, float top, AlertLevel level) {
        float size = s.plate;
        float round = size * 0.16f;
        float line = Figure.outline(level) * 0.35f / s.unit;
        if (line > 0) p.box(left - line, top - line, left + size + line, top + size + line, round + line, Marks.color(level), 0);
        p.box(left, top, left + size, top + size, round, 0xFF000000 | PLATE, 0);
        p.symbol(symbol, left, top, size);
    }

    /** The alert, or that Radar can miss things. */
    private void band(Pen p, Stage s, CarState state) {
        CarState.Say say = state.say;
        float middle = (s.bottom + s.end) / 2;
        float high = s.end - s.bottom;
        int lines = high >= 2 * Words.LINE * s.least ? 2 : 1;
        float room = 2 * s.right - s.text * 0.5f;
        if (say.alert.isEmpty()) {
            if (state.still || state.silent()) return;
            second.fit(p, texts.aid, texts.aidBrief, room, s.least, s.least, 1);
            second.draw(p, 0, middle, DIM);
            return;
        }
        // On one line there is no room for the side, but its cone shows it.
        String brief = lines == 1 && state.moved() ? texts.moved : say.alertBrief;
        float pad = s.text * 0.35f;
        alert.fit(p, say.alert, brief, room - 2 * pad, s.text, s.least, lines);
        p.box(-alert.width / 2 - pad, middle - alert.height() / 2, alert.width / 2 + pad, middle + alert.height() / 2, pad, PLATE, 0);
        alert.draw(p, 0, middle, Marks.color(say.level));
    }

    /** No picture at all: what is wrong and, below, what helps. While Radar runs, a sign that nobody overlooks stands above it. */
    private void message(Pen p, Stage s, CarState state) {
        CarState.Say say = state.say;
        boolean lost = state.lost();
        float room = 2 * s.right - 2 * s.text;
        message.fit(p, say.message, say.message, room, s.text * 1.15f, s.least, 2);
        float sign = lost ? s.text * 3 : 0;
        float height = message.height() + sign;
        float width = message.width;
        boolean two = !say.hint.isEmpty();
        if (two) {
            second.fit(p, say.hint, say.hint, room, Math.max(s.least, s.text * 0.85f), s.least, 2);
            two = height + second.height() < (s.end - s.top) * 0.8f;
            if (two) {
                height += second.height() + s.text * 0.2f;
                width = Math.max(width, second.width);
            }
        }
        float pad = s.text * 0.6f;
        // In the middle of the whole surface, because the band is empty then.
        float middle = (s.top + s.end) / 2;
        if (lost) {
            float line = Math.max(6, 3 / s.unit);
            p.box(-width / 2 - pad - line, middle - height / 2 - pad - line, width / 2 + pad + line,
                    middle + height / 2 + pad + line, pad + line, Marks.color(AlertLevel.WARNING), 0);
        }
        p.box(-width / 2 - pad, middle - height / 2 - pad, width / 2 + pad, middle + height / 2 + pad, pad, 0xFF000000 | PLATE, 0);
        float at = middle - height / 2;
        if (lost) {
            p.push(0, at + sign * 0.42f, sign / 80, 0);
            p.fill(Shape.CAMERA, TEXT);
            p.stroke(Shape.CROSSED_OUT, 0xFF000000 | PLATE, 18);
            p.stroke(Shape.CROSSED_OUT, Marks.color(AlertLevel.WARNING), 8);
            p.pop();
        }
        message.draw(p, 0, at + sign + message.height() / 2, TEXT);
        if (two) second.draw(p, 0, middle + height / 2 - second.height() / 2, DIM);
    }

    /** The own car: bigger than the others, and warm where they are cool. Its lights are the front, so that nobody mistakes it. */
    private static void car(Pen p) {
        p.stroke(Shape.CAR_WHEELS, WHEEL, 14);
        p.fill(Shape.CAR_BODY, OWN);
        p.fill(Shape.CAR_GLASS, 0xFF2A2722);
        p.stroke(Shape.CAR_FRONT_LIGHTS, WHITE, 8);
        p.stroke(Shape.CAR_REAR_LIGHTS, 0xFF8C7F6E, 7);
    }
}
