/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.Marks;
import com.hadesvault.radar.Watch;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

/**
 * Draws the car from above in the middle of what its cameras see. Around it is the ring: one arc for each view, which shows how
 * long ago Radar has looked there. Two layers: {@link #ground} changes only with the state of the cameras, an alert or the scale,
 * so it is kept as a picture; {@link #live} is drawn each time and needs no new memory. Blue means that Radar has looked, amber
 * and red are alerts, and nothing else has a colour. A side that is not watched is hatched and says so, because it must never look
 * like a side where nothing was found. No Android classes.
 */
final class CarDrawing {
    /** The few fixed words. */
    static final class Texts {
        /** "Not watched", by the order of Watch; the place where it stands says the side. Null for a watched side. */
        final String[] watch;
        /** Radar can miss things. It stands there whenever there is no alert. */
        final String aid;
        final String aidBrief;
        final String moved;
        /** The same for the view from above, with its name, because no place says which one it is. */
        final String[] above;
        /** What the signs mean: seen now, expected here, place not sure, time since the last look. */
        final String[] legend;

        Texts(String[] watch, String[] above, String aid, String aidBrief, String moved, String... legend) {
            this.watch = watch;
            this.above = above;
            this.aid = aid;
            this.aidBrief = aidBrief;
            this.moved = moved;
            this.legend = legend;
        }
    }

    private static final AlertLevel[] LEVELS = AlertLevel.values();
    /** Ready, because drawing must not need memory. */
    private static final String[] MORE = new String[100];
    /** Not a whole arc, so that its round ends stay inside of the light. In degrees. */
    private static final float ENDS = 3;
    /** Dashes of what is not watched, and dots of what is only partly watched, in pixels of the card. */
    private static final float DASH = 3, DASH_GAP = 11, DOT = 1, DOT_GAP = 7;
    /** What is only partly watched is weaker and does not reach so far. */
    private static final float PARTLY = 0.6f, PARTLY_FAR = 0.8f;
    /** The light of a view at its lens, of one that nobody has looked at for long, and of the others during an alert. */
    private static final float LIGHT = 0.27f, LIGHT_OLD = 0.07f, OTHERS = 0.55f;
    /** Steps of the way behind the car while it reverses, each one metre long. */
    private static final float[] BACK = {0.22f, 0.13f, 0.07f, 0.035f, 0.015f};
    /** Of a figure at a rough place. */
    private static final float SOFT = 0.6f;
    /** The light of a view is drawn so often, each time a little smaller, so that it has no hard edge. In degrees and as a share. */
    private static final int SOFT_EDGE = 3;
    private static final float EDGE = 0.55f, EDGE_FAR = 0.008f;
    /** The glow of an alert around its arc: in so many steps to so many pixels of the card, and how strong it begins. */
    private static final int GLOW = 14;
    private static final float GLOW_WIDE = 14, GLOW_STRONG = 0.34f;
    /** What reaches into the band fades away between these heights below its upper edge, in pixels of the card. */
    private static final float OVER_FROM = 4, OVER_TO = 13;
    private static final int BLACK = 0xFF000000, WHITE = 0xFFFFFFFF;

    static {
        for (int i = 0; i < MORE.length; i++) MORE[i] = "+" + i;
    }

    private final Texts texts;
    private final Figures figures;
    private final Words words = new Words();
    private final Words second = new Words();
    private final Words above = new Words();
    /** Left, upper, right and lower edge of the words of the band, from the last {@link #ground}. Empty without words. */
    final float[] said = new float[4];
    private final Shadow shadow = new Shadow();
    private Palette look = Palette.GRAPHITE;
    private Coat coat = Coat.GRAPHITE;

    CarDrawing(Texts texts, Figures figures) {
        this.texts = texts;
        this.figures = figures;
    }

    /** @param theme its name in the launcher */
    void theme(String theme) {
        look = Palette.of(theme);
        coat = Coat.of(theme);
    }

    // --- The ground: all that stays the same for a while

    /** @param lines both lines of the own lane are seen. @param ring how long ago Radar has looked at each side */
    void ground(Pen p, Stage s, CarState state, Ring ring, boolean lines) {
        p.area(box(0, 0, s.width, s.height), Fade.line(0, 0, 0, s.height, new int[]{look.top, look.bottom}, 0, 1), 0);
        boolean alarm = alarm(state);
        float lane = s.scale.lane * s.metre;
        if (lines) {
            float edge = 26 * s.size;
            float l = s.x - lane - edge;
            float r = s.x + lane + edge;
            float in = edge / (r - l);
            p.area(box(l, 0, r, s.height), Fade.line(l, 0, r, 0, new int[]{part(WHITE, 0), part(WHITE, 0.062f), part(WHITE, 0.082f),
                    part(WHITE, 0.062f), part(WHITE, 0)}, 0, in, 0.5f, 1 - in, 1), 0);
        }
        if (!state.still) for (Place side : CarState.SIDES) light(p, s, state, side, ring.steps[side.ordinal()] == 0, alarm);
        if (lines) {
            lane(p, s, s.x - lane, alarm);
            lane(p, s, s.x + lane, alarm);
        }
        if (s.scale == Stage.Scale.BACK) back(p, s);
        far(p, s);
        for (Place side : CarState.SIDES) groove(p, s, state, side);
        said(0, 0, 0, 0);
        if (s.bottom < s.height) band(p, s, state);
    }

    private static boolean alarm(CarState state) {
        return state.level().compareTo(AlertLevel.WARNING) >= 0;
    }

    private static boolean alarm(CarState state, Place side) {
        return state.level(side).compareTo(AlertLevel.WARNING) >= 0;
    }

    /** What a view looks at. */
    private void light(Pen p, Stage s, CarState state, Place place, boolean old, boolean alarm) {
        CarState.Side side = state.side(place);
        if (!side.watch.watched()) {
            float[] all = s.view(place, 1);
            p.area(all, part(BLACK, 0.42f), 0);
            p.hatch(all, 13 * s.size, part(look.off, 0.34f), 1.6f * s.size);
            return;
        }
        float far = side.watch == Watch.PARTLY ? PARTLY_FAR : 1;
        float[] all = s.view(place, far);
        float x = all[0];
        float y = all[1];
        float middle = s.middle(place);
        float radius = 1.04f * (float) Math.hypot(s.ringX(middle, far) - x, s.ringY(middle, far) - y);
        if (alarm(state, place)) {
            int[] c = Palette.alert(state.level(place));
            p.area(all, Fade.round(x, y, radius, new int[]{part(c[1], 0.72f), part(c[1], 0.2f)}, 0, 1), 0);
            p.area(all, part(c[0], 0.5f), 1.2f * s.size);
            return;
        }
        float light = (old ? LIGHT_OLD : LIGHT) * (side.watch == Watch.PARTLY ? PARTLY : 1) * (alarm ? OTHERS : 1) / SOFT_EDGE;
        Fade fade = Fade.round(x, y, radius, new int[]{part(look.beam, light), part(look.beam, light * 0.5f), part(look.beam, light * 0.12f)},
                0, 0.45f, 1);
        for (int i = 0; i < SOFT_EDGE; i++) p.area(s.view(place, far * (1 - EDGE_FAR * i), EDGE * i), fade, 0);
    }

    /** Dashes from the upper edge to beside the own car, paler at both ends. Behind the car nobody looks for lines. */
    private void lane(Pen p, Stage s, float x, boolean alarm) {
        float half = 1.6f * s.size;
        float from = 0;
        float to = s.y + 0.4f * s.metre;
        float step = 2 * s.metre;
        for (float y = to; y > from; y -= step) {
            float top = Math.max(from, y - 1.05f * s.metre);
            float at = ((y + top) / 2 - from) / (to - from);
            float strength = 0.85f * Math.min(1, Math.min(at, 1 - at) / 0.16f) * (alarm ? 0.72f : 1);
            p.box(x - half, top, x + half, y, half, part(look.lane, strength), 0);
        }
    }

    /** The way straight back, as wide as the car. It says nothing about what lies there. */
    private void back(Pen p, Stage s) {
        float top = s.y + Stage.CAR_LONG * s.metre;
        float half = 0.95f * s.metre;
        for (int i = 0; i < BACK.length; i++) {
            float y = top + i * s.metre;
            if (y + s.metre > s.bottom) break;
            p.box(s.x - half, y + (i > 0 ? 1.5f : 0), s.x + half, y + s.metre, 0, part(look.text, BACK[i]), 0);
        }
        for (int way = -1; way <= 1; way += 2) {
            float x = s.x + way * half;
            float end = Math.min(s.bottom, top + 4 * s.metre);
            p.area(box(x - 1, top, x + 1, end), Fade.line(0, top, 0, end, new int[]{part(look.text, 0.5f), part(look.text, 0)}, 0, 1), 0);
        }
    }

    /** Towards the ring and behind it, it gets dark: what is far is not known. */
    private void far(Pen p, Stage s) {
        int steps = 10;
        for (int i = 0; i < steps; i++) {
            // Each one lies over all that is farther out, so together they get darker without an edge.
            float share = 0.72f + 0.28f * i / steps;
            p.area(around(s, s.ringRx * 1.28f * share, s.ringRy * 1.3f * share), part(look.top, 0.12f), 0);
        }
    }

    /** All of the surface but an oval around the middle of the ring. */
    private static float[] around(Stage s, float rx, float ry) {
        int steps = 48;
        float[] c = new float[2 * (steps + 7)];
        float[] outer = {s.ringX, 0, s.width, 0, s.width, s.height, 0, s.height, 0, 0, s.ringX, 0};
        // Against the outer way, so that the inside stays free with every rule of filling.
        for (int i = 0; i <= steps; i++) {
            double at = Math.toRadians(-90 - 360.0 * i / steps);
            c[2 * i] = s.ringX + rx * (float) Math.cos(at);
            c[2 * i + 1] = s.ringY + ry * (float) Math.sin(at);
        }
        System.arraycopy(outer, 0, c, 2 * steps + 2, outer.length);
        return c;
    }

    /** Where the arc of a view runs, and the arc itself when it does not depend on the time. */
    private void groove(Pen p, Stage s, CarState state, Place place) {
        float width = width(s, place);
        float half = s.half(place) - ENDS;
        float from = s.middle(place) - half;
        boolean watched = state.still || state.side(place).watch.watched();
        if (!watched) {
            p.broken(s.ringX, s.ringY, s.ringRx, s.ringRy, from, 2 * half, part(look.off, 0.75f), width, DASH * s.size, DASH_GAP * s.size);
        } else {
            p.arc(s.ringX, s.ringY, s.ringRx, s.ringRy, from, 2 * half, part(BLACK, 0.42f), width + 3 * s.size, 0, 0);
            p.arc(s.ringX, s.ringY, s.ringRx, s.ringRy, from, 2 * half, part(look.text, 0.1f), width, 0, 0);
        }
        if (!alarm(state, place)) return;
        int[] c = Palette.alert(state.level(place));
        // From the outside in, each one so strong that all together fall off evenly.
        float before = 0;
        for (int i = GLOW; i > 0; i--) {
            float strong = GLOW_STRONG * (1 - (i - 1f) / GLOW) * (1 - (i - 1f) / GLOW);
            p.arc(s.ringX, s.ringY, s.ringRx, s.ringRy, from, 2 * half, part(c[1], 1 - (1 - strong) / (1 - before)),
                    width + (4 + 2 * GLOW_WIDE * i / GLOW) * s.size, 0, 0);
            before = strong;
        }
        float top = Math.min(s.ringY(from, 1), Math.min(s.ringY(from + 2 * half, 1), s.ringY(s.middle(place), 1)));
        float end = Math.max(s.ringY(from, 1), Math.max(s.ringY(from + 2 * half, 1), s.ringY(s.middle(place), 1)));
        p.arc(s.ringX, s.ringY, s.ringRx, s.ringRy, from, 2 * half, Fade.line(0, top, 0, end, c, 0, 1), width + 4 * s.size);
    }

    /** While the car reverses, the view behind it counts most. */
    private static float width(Stage s, Place place) {
        return s.ringWidth + (s.scale == Stage.Scale.BACK && place == Place.REAR ? 3 * s.size : 0);
    }

    // --- The band with the words: the alert, or that Radar can miss things

    private void band(Pen p, Stage s, CarState state) {
        float from = s.bottom - (s.full ? 33 * s.size : 0);
        p.area(box(0, from, s.width, s.height), Fade.line(0, from, 0, s.height, new int[]{part(look.bottom, 0), part(look.bottom, 0.86f),
                look.bottom}, 0, 0.45f, 1), 0);
        CarState.Say say = state.say;
        float middle = s.full ? s.bottom + 24 * s.size : (s.bottom + s.height) / 2;
        if (!say.alert.isEmpty()) {
            plate(p, s, state);
        } else if (!state.still && !state.silent()) {
            float size = Math.max(s.least, (s.full ? 20 : 18) * s.size);
            words.fit(p, texts.aid, texts.aidBrief, s.width - s.least, size, s.least, s.height - s.bottom >= 2.3f * s.least ? 2 : 1);
            words.draw(p, s.x, middle, s.full ? look.text : look.dim);
            float half = words.width / 2 + 0.3f * s.least;
            float high = words.height() / 2;
            said(s.x - half, middle - high, s.x + half, middle + high);
            if (s.full && state.drive.stands()) legend(p, s, middle + high);
        }
    }

    private void said(float l, float t, float r, float b) {
        said[0] = l;
        said[1] = t;
        said[2] = r;
        said[3] = b;
    }

    /** Whether a figure reaches into the band. Then the ground goes over it again as {@link #over} says, and all of its words. */
    static boolean below(Stage s, Things things) {
        if (s.bottom >= s.height) return false;
        for (int i = 0; i < things.count; i++) {
            Things.Thing t = things.all[i];
            // With its shadow or its trail.
            float more = (t.speed > 0 ? Figures.TRAIL_MOST : 0.5f) * s.metre;
            if (t.y + Math.max(t.down, t.soft || t.doubt ? t.patchY : 0) + more > s.bottom) return true;
        }
        return false;
    }

    /** How much of the ground lies over the figures, as alpha: a long vehicle behind the car is not cut off, it fades away. Needs memory. */
    static Fade over(Stage s) {
        return Fade.line(0, s.bottom + OVER_FROM * s.size, 0, s.bottom + OVER_TO * s.size, new int[]{0, BLACK}, 0, 1);
    }

    /** It takes the place of the other words, so it covers neither the ring nor what stands behind the car. */
    private void plate(Pen p, Stage s, CarState state) {
        CarState.Say say = state.say;
        float high = Math.min(s.height - s.bottom, Math.max(50 * s.size, 1.4f * s.least));
        boolean alarm = say.level.compareTo(AlertLevel.WARNING) >= 0;
        Place side = null;
        for (Place place : CarState.SIDES) if (alarm && state.side(place).level == say.level) side = place;
        float middle = s.full ? (s.bottom + s.height) / 2 : Math.min(s.bottom - 4 * s.size + high / 2, s.height - high / 2);
        float arrow = side == null || s.little ? 0 : 1.5f * s.text;
        float pad = Math.min(s.text, Math.max(0.6f * s.least, 0.046f * s.width));
        int lines = high >= 2 * Words.LINE * s.least ? 2 : 1;
        // On one line there is no room for the side, but its light shows it.
        String brief = lines == 1 && state.moved() ? texts.moved : say.alertBrief;
        words.fit(p, say.alert, brief, s.width - 2 * pad - arrow - 4, s.text, s.least, lines);
        float half = Math.min(s.width / 2f - 1, (words.width + arrow) / 2 + pad);
        float round = Math.min(high / 2, 13 * s.size);
        int[] c = alarm ? Palette.alert(say.level) : new int[]{look.plate, look.plateLow};
        p.box(s.x - half + 1, middle - high / 2 + 3, s.x + half - 1, middle + high / 2 + 2, round, part(BLACK, 0.45f), 0);
        float[] plate = rounded(s.x - half, middle - high / 2, s.x + half, middle + high / 2, round);
        p.area(plate, Fade.line(0, middle - high / 2, 0, middle + high / 2, c, 0, 1), 0);
        p.area(plate, part(WHITE, alarm ? 0.4f : 0.12f), 1);
        said(s.x - half - 1, middle - high / 2 - 1, s.x + half + 1, middle + high / 2 + 3);
        int ink = alarm ? Palette.INK : look.text;
        if (arrow > 0) arrow(p, s.x - half + pad + 0.5f * s.text, middle, 0.5f * s.text, side, ink);
        words.draw(p, s.x + arrow / 2, middle, ink);
    }

    private static void arrow(Pen p, float x, float y, float r, Place side, int color) {
        p.push(x, y, r, side == Place.FRONT ? 0 : side == Place.RIGHT ? 90 : side == Place.REAR ? 180 : 270);
        p.area(new float[]{0, -1, 0.95f, -0.05f, 0.68f, 0.22f, 0.19f, -0.27f, 0.19f, 1, -0.19f, 1, -0.19f, -0.27f, -0.68f, 0.22f, -0.95f,
                -0.05f}, color, 0);
        p.pop();
    }

    /** Only on the whole screen, only while the car stands, and never so near that it disturbs the words above it. */
    private void legend(Pen p, Stage s, float from) {
        float size = Math.max(s.least, 17 * s.size);
        float y = s.bottom + 61 * s.size;
        if (y - 0.6f * size < from || y + 0.6f * size > s.height) return;
        float sign = 34 * s.size;
        float gap = 26 * s.size;
        float metre = 8.5f * s.size;
        String off = texts.watch[Watch.NOT.ordinal()];
        float all = p.textWidth(off, size) + sign;
        for (String t : texts.legend) all += p.textWidth(t, size) + sign + gap;
        if (all > s.width - s.least) return;
        float x = (s.width - all) / 2;
        said(0, said[1], s.width, s.height);
        for (int i = 0; i <= texts.legend.length; i++) {
            float at = x + sign * 0.35f;
            if (i == 0) small(p, Figure.CAR, Figure.Look.SEEN, at, y, metre);
            else if (i == 1) small(p, Figure.CAR, Figure.Look.EXPECTED, at, y, metre);
            else if (i == 2) {
                Figures.patch(p, coat, at, y, 1.9f * metre, 3 * metre, 1);
                // Pale, as it is around the car.
                float scale = Figure.VEHICLE.scale(metre, Figure.Look.SEEN);
                p.push(at, y, scale, 0);
                Figure.VEHICLE.plain(p, coat, Figure.Look.SEEN, 1, SOFT, scale);
                p.pop();
            } else if (i == 3) {
                p.arc(at, y + 8 * s.size, 14 * s.size, 14 * s.size, -140, 100, part(look.text, 0.18f), 4 * s.size, 0, 0);
                p.arc(at, y + 8 * s.size, 14 * s.size, 14 * s.size, -115, 50, look.arc, 4 * s.size, 0, 0);
            } else camera(p, at, y, 0.36f * s.size, look.text, look.bottom);
            String t = i < texts.legend.length ? texts.legend[i] : off;
            p.text(t, x + sign, y, size, look.dim);
            x += sign + p.textWidth(t, size) + gap;
        }
    }

    private void small(Pen p, Figure f, Figure.Look how, float x, float y, float metre) {
        p.push(x, y, 1, 0);
        f.paint(p, coat, metre, 0, how);
        p.pop();
    }

    // --- What changes from one moment to the next

    void live(Pen p, Stage s, CarState state, Things things, Ring ring) {
        figures.begin(coat, s.metre);
        boolean alarm = alarm(state);
        shadows(p, s, state, things);
        for (Place side : CarState.SIDES) arc(p, s, state, side, ring.shares[side.ordinal()], alarm);
        for (int i = 0; i < things.count; i++) if (things.all[i].carried) thing(p, s, things.all[i]);
        // The most urgent last, so that nothing covers it.
        for (AlertLevel level : LEVELS) {
            for (int i = 0; i < things.count; i++) {
                if (!things.all[i].carried && things.all[i].level == level && !before(s, things.all[i])) thing(p, s, things.all[i]);
            }
        }
        figures.draw(p, Figure.OWN, s.x, s.y, 0, Figure.Look.SEEN, 1, 1);
        if (state.drive.back) lamps(p, s);
        for (Place side : CarState.SIDES) lens(p, s, state, side);
        for (AlertLevel level : LEVELS) {
            for (int i = 0; i < things.count; i++) {
                if (!things.all[i].carried && things.all[i].level == level && before(s, things.all[i])) thing(p, s, things.all[i]);
            }
        }
        if (!state.still && !state.silent()) {
            for (Place side : CarState.SIDES) notWatched(p, s, state, side);
            aboveNotWatched(p, s, state);
        }
        if (things.moved) {
            float scale = Things.movedScale(s);
            p.push(things.movedX, things.movedY, scale, 0);
            Figure.MOVED.draw(p, AlertLevel.NOTICE, scale);
            p.pop();
        }
        for (Place side : CarState.SIDES) {
            int more = things.more[side.ordinal()];
            if (more > 0) more(p, s, more, things.moreX[side.ordinal()], things.moreY[side.ordinal()]);
        }
    }

    /** Who stands upright close behind the car: his head reaches over it. */
    private static boolean before(Stage s, Things.Thing t) {
        return t.figure.upright() && t.y > s.y && t.top() < s.y + Stage.CAR_LONG * s.metre && Math.abs(t.x - s.x) < t.halfW + Stage.CAR_WIDE * s.metre;
    }

    /** The white lamps of the own car while it reverses. */
    private void lamps(Pen p, Stage s) {
        float y = s.y + 2.08f * s.metre;
        for (int way = -1; way <= 1; way += 2) {
            float x = s.x + way * 0.62f * s.metre;
            p.oval(x, y, 0.36f * s.metre, 0.19f * s.metre, part(WHITE, 0.35f), 0);
            p.oval(x, y, 0.25f * s.metre, 0.1f * s.metre, part(WHITE, 0.9f), 0);
        }
    }

    /** How long ago Radar has looked there: it gets shorter from both ends. */
    private void arc(Pen p, Stage s, CarState state, Place place, float share, boolean alarm) {
        if (share <= 0 || alarm(state, place)) return;
        boolean partly = state.side(place).watch == Watch.PARTLY;
        float width = width(s, place) * (partly ? 0.5f : 1);
        float half = (s.half(place) - ENDS) * share;
        int color = Palette.mix(look.bottom, look.arc, (alarm ? OTHERS : 1) * (0.6f + 0.32f * share));
        p.arc(s.ringX, s.ringY, s.ringRx, s.ringRy, s.middle(place) - half, 2 * half, color, width, partly ? DOT * s.size : 0,
                DOT_GAP * s.size);
    }

    /** Radar cannot see behind a big vehicle, so the light stops there. A help for the eye, no alert depends on it. */
    private void shadows(Pen p, Stage s, CarState state, Things things) {
        int left = Shadow.MOST;
        // The nearest are the first in the list.
        for (int i = 0; i < things.count && left > 0; i++) {
            if (!things.all[i].hides || !shadow.of(things.all[i], s, state)) continue;
            p.area(shadow.corners, look.shadow, 0);
            left--;
        }
    }

    private void thing(Pen p, Stage s, Things.Thing t) {
        if (t.carried) {
            figures.draw(p, t.figure, t.x, t.y, t.turn, Figure.Look.EXPECTED, 1, t.strength);
            return;
        }
        Figure.Look how = Figure.Look.of(t.level);
        if (t.patchPart > 0) Figures.patch(p, coat, t.x, t.y, t.patchX, t.patchY, t.there * t.patchPart);
        if (t.speed > 0 && t.there == 1) figures.trail(p, t.figure, t.x, t.y, t.turn, how, t.speed);
        // Less sure is always paler, but never an alert.
        figures.draw(p, t.figure, t.x, t.y, t.turn, how, t.tone, how.alert() ? 1 : t.there * (1 - (1 - SOFT) * t.softPart));
    }

    private void lens(Pen p, Stage s, CarState state, Place place) {
        float r = Math.max(2.2f, (s.full ? 4.6f : 3.2f) * s.size);
        boolean on = !state.still && state.side(place).watch.watched();
        int color = alarm(state, place) ? Palette.alert(state.level(place))[0] : on ? look.lens : look.off;
        p.circle(s.lensX(place), s.lensY(place), r, look.top, 0);
        p.circle(s.lensX(place), s.lensY(place), r, color, r * 0.55f);
    }

    /** A crossed-out camera and the words in the middle of that view. */
    private void notWatched(Pen p, Stage s, CarState state, Place place) {
        CarState.Side side = state.side(place);
        // The plate names the thing of the alert, and its figure needs the room.
        if (side.watch.watched() || side.urgent) return;
        String text = texts.watch[side.watch.ordinal()];
        float size = Math.max(s.least, 18 * s.size);
        float half = p.textWidth(text, size) / 2 + 0.2f * size;
        float x = s.ringX(s.middle(place), 0.66f);
        float y = s.ringY(s.middle(place), 0.66f);
        boolean sign = !s.little;
        if (s.scale == Stage.Scale.BACK && place == Place.FRONT) {
            // The own car stands there; beside its front is room.
            x = s.ringX + 0.62f * s.ringRx;
            y = s.ringY - s.ringRy + 0.7f * size;
            sign = false;
        }
        float r = 19 * s.size;
        float high = 0.72f * size;
        float below = sign ? r + high + 4 * s.size : 0;
        // The words stay inside of the surface and beside the own car.
        if (Stage.aside(place)) {
            float room = Stage.CAR_WIDE * s.metre + half + 2;
            x = place == Place.LEFT ? Math.min(x, s.x - room) : Math.max(x, s.x + room);
        }
        x = Math.max(half + 1, Math.min(s.width - half - 1, x));
        y = Math.max(sign ? r + 1 : high, Math.min(s.bottom - below - high, y));
        if (sign) {
            p.circle(x, y, r, look.top, 0);
            p.circle(x, y, r, part(look.off, 0.5f), s.size);
            camera(p, x, y, 0.41f * s.size, look.text, look.top);
        }
        p.box(x - half, y + below - high, x + half, y + below + high, 8 * s.size, part(look.top, 0.9f), 0);
        p.text(text, x - half + 0.2f * size, y + below, size, look.text);
    }

    /** The view from above is lost, and each side has a camera of its own, so nothing else would say it. */
    private void aboveNotWatched(Pen p, Stage s, CarState state) {
        CarState.Side side = state.around;
        if (!side.camera || side.watch == Watch.YES || side.urgent) return;
        for (Place place : CarState.SIDES) if (!state.side(place).camera) return;
        String text = texts.above[side.watch.ordinal()];
        // On a very small car the words reach over its sides.
        float room = Math.min(s.width - 0.7f * s.least, Math.max(4 * s.metre, 7 * s.least));
        above.fit(p, text, text, room, Math.max(s.least, 18 * s.size), s.least, 2);
        float half = above.width / 2 + 0.3f * s.least;
        float high = above.height() / 2 + 0.1f * s.least;
        float y = Math.max(high + 1, Math.min(s.bottom - high - 1, s.y));
        p.box(s.x - half, y - high, s.x + half, y + high, 8 * s.size, part(look.top, 0.9f), 0);
        above.draw(p, s.x, y, look.text);
    }

    private static void camera(Pen p, float x, float y, float scale, int color, int ground) {
        p.push(x, y, scale, 0);
        p.stroke(Shape.CAMERA, color, 5);
        p.stroke(Shape.CROSSED_OUT, ground, 14);
        p.stroke(Shape.CROSSED_OUT, color, 5);
        p.pop();
    }

    /** So many more were recognised at this side than are drawn. */
    private void more(Pen p, Stage s, int count, float x, float y) {
        String text = MORE[Math.min(count, MORE.length - 1)];
        float w = Things.moreWide(s) / 2;
        float h = Things.moreHigh(s) / 2;
        float size = Math.max(s.least, 18 * s.size);
        p.box(x - w, y - h, x + w, y + h, 0.3f * h * 2, part(look.plate, 0.85f), 0);
        p.text(text, x - p.textWidth(text, size) / 2, y, size, look.text);
    }

    /** No side is watched: what is wrong and, below, what helps. While Radar runs, a sign that nobody overlooks stands above it. */
    void message(Pen p, Stage s, CarState state) {
        if (!state.silent()) return;
        CarState.Say say = state.say;
        boolean lost = state.lost();
        float room = s.width - 2 * s.text;
        words.fit(p, say.message, say.message, room, s.text * 1.1f, s.least, 2);
        float sign = lost ? s.text * 2.6f : 0;
        float height = words.height() + sign;
        float width = words.width;
        boolean two = !say.hint.isEmpty();
        if (two) {
            second.fit(p, say.hint, say.hint, room, Math.max(s.least, s.text * 0.85f), s.least, 2);
            two = height + second.height() < s.height * 0.8f;
            if (two) {
                height += second.height() + s.text * 0.2f;
                width = Math.max(width, second.width);
            }
        }
        float pad = s.text * 0.6f;
        float middle = s.height / 2f;
        float round = Math.max(8, 13 * s.size);
        int amber = Palette.alert(AlertLevel.WARNING)[1];
        p.box(s.x - width / 2 - pad, middle - height / 2 - pad, s.x + width / 2 + pad, middle + height / 2 + pad, round, look.bottom, 0);
        if (lost) {
            p.box(s.x - width / 2 - pad, middle - height / 2 - pad, s.x + width / 2 + pad, middle + height / 2 + pad, round, amber,
                    Math.max(3, 3 * s.size));
        }
        float at = middle - height / 2;
        if (lost) camera(p, s.x, at + sign * 0.42f, sign / 80, amber, look.bottom);
        words.draw(p, s.x, at + sign + words.height() / 2, look.text);
        if (two) second.draw(p, s.x, middle + height / 2 - second.height() / 2, look.dim);
    }

    // --- Forms

    private static int part(int color, float part) {
        return Palette.part(color, part);
    }

    private static float[] box(float l, float t, float r, float b) {
        return new float[]{l, t, r, t, r, b, l, b};
    }

    private static float[] rounded(float l, float t, float r, float b, float round) {
        int steps = 6;
        float[] c = new float[8 * (steps + 1)];
        for (int i = 0; i < c.length / 2; i++) {
            int corner = i / (steps + 1);
            double at = Math.toRadians(180 + 90 * corner + 90.0 * (i % (steps + 1)) / steps);
            c[2 * i] = (corner == 0 || corner == 3 ? l + round : r - round) + round * (float) Math.cos(at);
            c[2 * i + 1] = (corner < 2 ? t + round : b - round) + round * (float) Math.sin(at);
        }
        return c;
    }
}
