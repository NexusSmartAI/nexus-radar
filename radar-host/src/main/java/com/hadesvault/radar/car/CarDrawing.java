/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.Marks;
import com.hadesvault.radar.Symbols;
import com.hadesvault.radar.core.car.Turn;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the car from above in the middle of what its cameras see, always dark. Two layers: {@link #ground} changes only with
 * the state of the cameras, so it can be kept as a picture; {@link #live} is drawn each time and needs no new memory while
 * the words stay the same. A side glows only while its camera gives a live picture. No Android classes.
 */
final class CarDrawing {
    /** The few fixed words. */
    static final class Texts {
        final String noPicture;
        final String notWatched;
        final String moved;
        final String recognised;
        /** Name of the view from above. */
        final String above;

        Texts(String noPicture, String notWatched, String moved, String recognised, String above) {
            this.noPicture = noPicture;
            this.notWatched = notWatched;
            this.moved = moved;
            this.recognised = recognised;
            this.above = above;
        }
    }

    static final int GROUND = 0xFF0B0714;
    static final int TEXT = 0xFFF1ECFB;
    private static final int DIM = 0xFFB3A6D1;
    private static final int PLATE = 0xE6101416;
    private static final int LANE = 0xFF7A5A33;
    private static final int AMBER = 0xFFFFB84D;
    private static final int PALE = 0xFFFFE3B3;
    private static final int OFF = 0xFF6F6485;
    private static final int HATCH = 0x7A6F6485;
    private static final int DARK = 0xFF33200F;
    private static final int RED = 0xFFFF5449;
    private static final int WHEEL = 0xFF000000;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int BLUE = 0xFF56CCF2;
    /** Of the turn signal. Not amber, which warns, and not green, which would look like "go". */
    static final int SIGNAL = 0xFF1F6FB5;
    private static final int SIGNAL_MS = 500;
    /** On the bonnet of the own car, so that it covers nothing that was found. */
    private static final float[] SIGNAL_LEFT = {-44, -78, -12, -98, -12, -58};
    private static final float[] SIGNAL_RIGHT = {44, -78, 12, -98, 12, -58};
    /** The lights of the cones, by the order of Place: near the lens and at the far side. */
    private static final int[] NEAR = {0xD9FFB84D, 0xE6FF7A5C, 0xB3FFD98A, 0xB3FFD98A, 0x8CFFD98A};
    private static final int[] FAR = {0x0AFFB84D, 0x14FF7A5C, 0x05FFD98A, 0x05FFD98A, 0x05FFD98A};
    /** Lines at the edge of a cone, in units. */
    private static final float MOVED_WIDTH = 7;

    private final Texts texts;
    private final Words alert = new Words();
    private final Words note = new Words();
    private final Words message = new Words();

    CarDrawing(Texts texts) {
        this.texts = texts;
    }

    // --- The ground, the cones and the own car

    void ground(Pen p, Stage s, CarState state) {
        p.push(s.x, s.y, s.unit, false);
        p.box(s.left, s.top, s.right, s.end, 0, GROUND, 0, false);
        p.lane(-Stage.LANE, s.top, s.bottom, LANE, 8);
        p.lane(Stage.LANE, s.top, s.bottom, LANE, 8);
        around(p, s, state.around);
        for (Place side : CarState.SIDES) cone(p, s, state, side);
        // The coloured edges last, so that no other cone covers them.
        for (Place side : CarState.SIDES) edge(p, s.edge(side), state.side(side));
        p.push(0, 0, Stage.CAR, false);
        car(p, 0xFFF6EAD8, DARK, true);
        p.pop();
        for (Place side : CarState.SIDES) {
            if (state.still || state.side(side).camera) {
                lens(p, s, Stage.lensX(side), Stage.lensY(side), state.side(side).light);
            }
        }
        if (state.around.camera) lens(p, s, 0, 20, state.around.light);
        // Else the sentence in the middle would cover half of these words.
        if (!state.still && !state.silent()) {
            for (Place side : CarState.SIDES) sideWords(p, s, state, side);
            aboveWords(p, s, state);
        }
        p.pop();
    }

    private void around(Pen p, Stage s, CarState.Side side) {
        if (side.light != CarState.Light.LIT && side.light != CarState.Light.WEAK) return;
        float[] all = {s.left, s.top, s.right, s.top, s.right, s.bottom, s.left, s.bottom};
        glow(p, all, 0, 0, Math.min(420, Math.max(s.right, s.bottom) * 1.05f), side, Place.TOP);
        float in = 6;
        edge(p, new float[]{s.left + in, s.top + in, s.right - in, s.top + in, s.right - in, s.bottom - in, s.left + in,
                s.bottom - in}, side);
    }

    private void cone(Pen p, Stage s, CarState state, Place place) {
        CarState.Side side = state.side(place);
        float[] c = s.cone(place);
        if (state.still) {
            p.area(c, 0x73332A47, 0);
            p.area(c, 0x8C6F6485, 3);
            return;
        }
        switch (side.light) {
            case LIT:
            case WEAK:
                glow(p, c, c[0], c[1], s.depth(place) * 1.3f, side, place);
                break;
            case DARK:
                p.hatch(c, 26, HATCH, 3);
                p.area(c, OFF, Math.max(3, 1.5f / s.unit));
                break;
            default: // Nothing glows where nobody looks.
        }
    }

    private static void glow(Pen p, float[] c, float x, float y, float radius, CarState.Side side, Place place) {
        int near = NEAR[place.ordinal()];
        int far = FAR[place.ordinal()];
        if (side.level == AlertLevel.DANGER) {
            near = 0xF2FF5449;
            far = 0x66FF5449;
        } else if (side.level == AlertLevel.WARNING) {
            near = 0xE6FFB84D;
            far = 0x47FFB84D;
        } else if (side.light == CarState.Light.WEAK) {
            near = weaker(near);
            far = weaker(far);
        }
        p.glow(c, x, y, radius, near, far);
    }

    private static int weaker(int color) {
        return (color >>> 24) / 2 << 24 | color & 0xFFFFFF;
    }

    /** The level shows in the colour and in the width. */
    private static void edge(Pen p, float[] c, CarState.Side side) {
        if (side.level == AlertLevel.DANGER) p.area(c, RED, 14);
        else if (side.level == AlertLevel.WARNING) p.area(c, AMBER, 10);
        else if (side.moved) p.area(c, AMBER, MOVED_WIDTH);
    }

    private static void lens(Pen p, Stage s, float x, float y, CarState.Light light) {
        boolean on = light == CarState.Light.LIT || light == CarState.Light.WEAK;
        float r = Math.max(9.5f, 4 / s.unit);
        p.circle(x, y, r, on ? DARK : GROUND, 0);
        p.circle(x, y, r, on ? AMBER : OFF, Math.max(5, 2 / s.unit));
    }

    /** What is wrong at this side. A side without a word is watched. */
    private void sideWords(Pen p, Stage s, CarState state, Place place) {
        CarState.Side side = state.side(place);
        boolean none = side.light == CarState.Light.NONE;
        if (!none && !state.missing(place)) return;
        boolean aside = Stage.aside(place);
        float x = s.middleX(place);
        float y = s.middleY(place);
        // Before and behind the car the words can be as wide as the picture.
        float room = aside ? 2 * Math.min(s.right - Math.abs(x), Math.abs(x) - Stage.CAR_SIDE) - 8 : 2 * s.right - 16;
        float high = aside ? s.bottom : s.bottom - Stage.CAR_END - 4;
        if (none) words(p, s, x, y, room, high, DIM, texts.notWatched);
        else words(p, s, x, y, room, high, TEXT, texts.noPicture, side.problem);
    }

    /** Each side has a camera of its own, so none of them says that the view from above is missing. It stands on the car. */
    private void aboveWords(Pen p, Stage s, CarState state) {
        if (!state.missing(Place.TOP)) return;
        for (Place side : CarState.SIDES) if (!state.side(side).camera) return;
        // On a very small car the words reach over its sides.
        words(p, s, 0, 0, Math.max(2 * Stage.CAR_SIDE - 12, 5.4f * s.least), 2 * Stage.CAR_END - 12, TEXT, texts.above, texts.noPicture,
                state.around.problem);
    }

    /** One below the other, on one or two lines each. Needs memory, so only for the ground. @param first colour of the first */
    private static void words(Pen p, Stage s, float x, float y, float room, float high, int first, String... all) {
        List<Words> shown = new ArrayList<>();
        float height = 0;
        float width = 0;
        for (String text : all) {
            if (text.isEmpty() || !shown.isEmpty() && text.equals(all[0])) continue;
            Words w = new Words();
            w.fit(p, text, text, room, s.least, s.least, high - height < s.least * Words.LINE * 2 ? 1 : 2);
            // A cut word would only be a riddle.
            if (!shown.isEmpty() && (w.cut || height + w.height() > high)) continue;
            shown.add(w);
            height += w.height();
            width = Math.max(width, w.width);
        }
        float pad = s.least * 0.35f;
        p.box(x - width / 2 - pad, y - height / 2 - pad / 2, x + width / 2 + pad, y + height / 2 + pad / 2, pad, GROUND, 0,
                false);
        float at = y - height / 2;
        for (Words w : shown) {
            w.draw(p, x, at + w.height() / 2, w == shown.get(0) ? first : DIM);
            at += w.height();
        }
    }

    /** A small arrow blinks on the own car while the side of its turn signal is surely known. It says nothing about that side. */
    static void signal(Pen p, Stage s, CarState state, long now) {
        if (state.turn != Turn.LEFT && state.turn != Turn.RIGHT || now / SIGNAL_MS % 2 != 0) return;
        p.push(s.x, s.y, s.unit * Stage.CAR, false);
        p.area(state.turn == Turn.LEFT ? SIGNAL_LEFT : SIGNAL_RIGHT, SIGNAL, 0);
        p.pop();
    }

    // --- What was found, and the words

    void live(Pen p, Stage s, CarState state, Things things) {
        p.push(s.x, s.y, s.unit, false);
        // Before the things: it can be about one camera only, while another one has found something.
        if (s.end > s.bottom && !state.say.alert.isEmpty() && !state.say.note.isEmpty()) groundNote(p, s, state.say, things);
        // The most urgent last, so that nothing covers it.
        for (AlertLevel level : LEVELS) {
            for (int i = 0; i < things.count; i++) {
                if (things.all[i].level == level) thing(p, s, things.all[i]);
            }
        }
        boolean moved = state.around.moved;
        for (Place side : CarState.SIDES) moved |= state.side(side).moved;
        if (moved) sign(p, Symbols.MOVED, things.movedX, things.movedY, s.plate);
        for (Place place : PLACES) {
            int more = things.more[place.ordinal()];
            if (more > 0) more(p, s, more, things.moreX[place.ordinal()], things.moreY[place.ordinal()]);
        }
        if (s.end > s.bottom) band(p, s, state);
        if (state.silent()) message(p, s, state.say);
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
        p.box(left, top, left + side, top + side, side * 0.16f, PLATE, 0, false);
        p.text(text, left + (side - p.textWidth(text, s.least)) / 2, top + side / 2, s.least, TEXT);
    }

    /** Dashed: recognised, which is experimental. */
    private static void thing(Pen p, Stage s, Things.Thing t) {
        // On the coloured ground of an alert the frame needs a dark one of its own.
        if (t.level.compareTo(AlertLevel.WARNING) >= 0) {
            p.box(t.left(), t.top(), t.x + t.halfW, t.y + t.halfH, 14, 0xB30B0714, 0, false);
        }
        if (!s.little) {
            p.push(t.x, t.y, t.scale, t.across);
            figure(p, t.kind, t.second());
            p.pop();
        }
        float width = Math.max(4, 2 / s.unit) * (t.level == AlertLevel.DANGER ? 2.4f : t.level == AlertLevel.WARNING ? 1.8f
                : t.level == AlertLevel.NOTICE ? 1.3f : 1);
        int color = t.level == AlertLevel.DANGER ? RED : t.level == AlertLevel.WARNING ? AMBER : PALE;
        p.box(t.left(), t.top(), t.x + t.halfW, t.y + t.halfH, 14, color, width, true);
        sign(p, t.kind.ordinal(), t.plateX, t.plateY, s.plate);
    }

    private static void sign(Pen p, int symbol, float left, float top, float size) {
        p.box(left, top, left + size, top + size, size * 0.16f, PLATE, 0, false);
        p.symbol(symbol, left, top, size);
    }

    /** The alert; without one the reason why nothing is recognised; without both, if there is room, what the lines mean. */
    private void band(Pen p, Stage s, CarState state) {
        CarState.Say say = state.say;
        float middle = (s.bottom + s.end) / 2;
        float high = s.end - s.bottom;
        int lines = high >= 2 * Words.LINE * s.least ? 2 : 1;
        float room = 2 * s.right - s.text * 0.5f;
        boolean alerted = !say.alert.isEmpty();
        if (alerted) {
            float symbol = say.symbol == Symbols.NONE ? 0 : Math.min(high * 0.92f, s.text * 1.9f);
            float gap = symbol == 0 ? 0 : s.text * 0.3f;
            // On one line there is no room for the side, but its cone shows it.
            String brief = lines == 1 && say.symbol == Symbols.MOVED ? texts.moved : say.alertBrief;
            alert.fit(p, say.alert, brief, room - symbol - gap - s.text * 0.4f, s.text, s.least, lines);
            float left = -(alert.width + symbol + gap) / 2;
            float half = Math.max(symbol, alert.height()) / 2;
            float pad = s.text * 0.35f;
            p.box(left - pad, middle - half, -left + pad, middle + half, pad, PLATE, 0, false);
            if (symbol > 0) p.symbol(say.symbol, left, middle - symbol / 2, symbol);
            alert.draw(p, left + symbol + gap + alert.width / 2, middle, Marks.color(say.level));
        }
        if (say.note.isEmpty()) {
            if (!alerted && !state.still && !state.silent()) legend(p, s, middle, room);
            return;
        }
        if (alerted) return;
        note.fit(p, say.note, say.noteBrief, room, Math.max(s.least, s.text * 0.8f), s.least, lines);
        note.draw(p, 0, middle, Marks.color(AlertLevel.NOTICE));
    }

    /** The alert has the band, so the note stands before or behind the car, where fewer things are. They are drawn over it. */
    private void groundNote(Pen p, Stage s, CarState.Say say, Things things) {
        note.fit(p, say.note, say.noteBrief, 2 * s.right - s.text * 0.5f, Math.max(s.least, s.text * 0.8f), s.least, 1);
        float pad = note.size * 0.35f;
        float half = note.width / 2 + pad;
        float high = note.height() + pad;
        float top = s.top + 6;
        float behind = s.bottom - 6 - high;
        if (things.under(-half, behind, half, behind + high) < things.under(-half, top, half, top + high)) top = behind;
        p.box(-half, top, half, top + high, pad, PLATE, 0, false);
        note.draw(p, 0, top + high / 2, Marks.color(AlertLevel.NOTICE));
    }

    private void legend(Pen p, Stage s, float middle, float room) {
        float size = s.least;
        float box = size * 1.05f;
        float gap = size * 0.45f;
        float one = p.textWidth(texts.moved, size);
        float two = p.textWidth(texts.recognised, size);
        float between = size * 1.4f;
        float all = one + two + 2 * (box + gap) + between;
        if (all > room) return;
        float x = -all / 2;
        float line = size * 0.14f;
        p.box(x, middle - box / 2, x + box, middle + box / 2, box * 0.25f, AMBER, line * 1.3f, false);
        p.text(texts.moved, x + box + gap, middle, size, DIM);
        x += box + gap + one + between;
        p.box(x, middle - box / 2, x + box, middle + box / 2, box * 0.25f, PALE, line, true);
        p.text(texts.recognised, x + box + gap, middle, size, DIM);
    }

    /** No picture at all: what is wrong and, below, what helps. */
    private void message(Pen p, Stage s, CarState.Say say) {
        float room = 2 * s.right - 2 * s.text;
        message.fit(p, say.message, say.message, room, s.text * 1.15f, s.least, 2);
        float height = message.height();
        float width = message.width;
        boolean two = !say.hint.isEmpty();
        if (two) {
            note.fit(p, say.hint, say.hint, room, Math.max(s.least, s.text * 0.85f), s.least, 2);
            two = height + note.height() < (s.end - s.top) * 0.8f;
            if (two) {
                height += note.height() + s.text * 0.2f;
                width = Math.max(width, note.width);
            }
        }
        float pad = s.text * 0.6f;
        p.box(-width / 2 - pad, -height / 2 - pad, width / 2 + pad, height / 2 + pad, pad, 0xF2101416, 0, false);
        message.draw(p, 0, -height / 2 + message.height() / 2, TEXT);
        if (two) note.draw(p, 0, height / 2 - note.height() / 2, DIM);
    }

    // --- The things from above. The colours only tell two neighbours apart.

    private static void figure(Pen p, Kind kind, boolean second) {
        switch (kind) {
            case PERSON:
                p.stroke(Shape.PERSON, WHITE, 10);
                p.circle(0, -30, 13, WHITE, 0);
                break;
            case BICYCLE:
                p.stroke(Shape.CYCLE_WHEELS, WHITE, 9);
                p.stroke(Shape.CYCLE_FRAME, BLUE, 7);
                rider(p, BLUE);
                break;
            case MOTORCYCLE:
                p.stroke(Shape.CYCLE_WHEELS, WHITE, 14);
                p.stroke(Shape.CYCLE_FRAME, 0xFF9DB2C9, 8);
                p.fill(Shape.MOTORCYCLE_TANK, 0xFF9DB2C9);
                rider(p, 0xFF4F9BEA);
                break;
            case CAR:
                if (second) car(p, 0xFF8BE3B0, 0xFF0F3322, false);
                else car(p, 0xFFB98AFF, 0xFF21123F, false);
                break;
            case BUS:
                p.stroke(Shape.BUS_WHEELS, WHEEL, 14);
                p.fill(Shape.BUS_BODY, 0xFFF2D27A);
                p.fill(Shape.BUS_GLASS, 0xFF3A2C0A);
                break;
            case TRUCK:
                p.stroke(Shape.TRUCK_WHEELS, WHEEL, 14);
                p.fill(Shape.TRUCK_CAB, BLUE);
                p.fill(Shape.TRUCK_GLASS, 0xFF0C2438);
                p.fill(Shape.TRUCK_BOX, 0xFFC9DCE6);
                p.stroke(Shape.TRUCK_LINES, 0xFF8FA6B3, 5);
                break;
            case VEHICLE: case VEHICLE_OR_CYCLE:
                p.fill(Shape.VEHICLE_BODY, 0xFFB4C0C9);
                p.fill(Shape.VEHICLE_GLASS, 0xFF26323A);
                break;
            case VAN:
                p.stroke(Shape.CAR_WHEELS, WHEEL, 14);
                p.fill(Shape.VEHICLE_BODY, 0xFF8FD6C2);
                p.fill(Shape.VAN_GLASS, 0xFF0F3322);
                break;
            case THREE_WHEELER:
                p.stroke(Shape.THREE_WHEELER_WHEELS, WHEEL, 12);
                p.fill(Shape.THREE_WHEELER_BODY, 0xFF6FCB8B);
                p.fill(Shape.THREE_WHEELER_ROOF, 0xFFF2D27A);
                break;
            case CONE: case POLE: case KERB: case BARRIER: case POTHOLE: case SPEED_HUMP: case OBJECT:
                p.fill(Shape.THING, 0xFFB4C0C9);
                break;
            case TRAIN:
                p.fill(Shape.TRAIN_BODY, 0xFFA9C7F5);
                p.fill(Shape.TRAIN_GLASS, 0xFF14264A);
                break;
            case SHEEP:
                animal(p, 0xFFF4F1EA, 0xFF8A8078);
                break;
            case ELEPHANT:
                p.stroke(Shape.ELEPHANT_TRUNK, 0xFF8E96A3, 8);
                p.fill(Shape.ELEPHANT_EARS, 0xFFC3C9D3);
                animal(p, 0xFFA9B0BC, 0xFF8E96A3);
                break;
            case COW:
                animal(p, 0xFFF1E3D0, 0xFFB98A62);
                break;
            default:
                animal(p, 0xFFE0B483, 0xFFC08F5C);
        }
    }

    private static void rider(Pen p, int color) {
        p.fill(Shape.RIDER, color);
        p.circle(0, -2, 13, WHITE, 0);
    }

    private static void animal(Pen p, int body, int head) {
        p.stroke(Shape.ANIMAL_LEGS, head, 8);
        p.fill(Shape.ANIMAL_BODY, body);
        p.fill(Shape.ANIMAL_HEAD, head);
    }

    private static void car(Pen p, int body, int glass, boolean lights) {
        p.stroke(Shape.CAR_WHEELS, WHEEL, 14);
        p.fill(Shape.CAR_BODY, body);
        p.fill(Shape.CAR_GLASS, glass);
        if (!lights) return;
        p.stroke(Shape.CAR_FRONT_LIGHTS, AMBER, 7);
        p.stroke(Shape.CAR_REAR_LIGHTS, 0xFFE5484D, 7);
    }
}
