/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.Watch;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

/**
 * Draws the own car on its road, seen from behind and above, with what its cameras see around it. On the road around the car lies the
 * halo: one band for each side, blue where Radar has looked, and amber or red towards the one thing that matters. The words stand
 * beside the road, or below it on a small surface. Two layers: {@link #ground} changes only with the state of the cameras or the view,
 * so it is kept as a picture; {@link #live} is drawn each time and needs no new memory. Nothing else has a colour. A side that is not
 * watched is hatched and says so, because it must never look like a side where nothing was found. No Android classes.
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
        /** The names of the four sides, for the words beside the road. */
        final String[] sides;
        /** Of the fixed sentence, when it begins like the brief one: what comes first, and what is more important. */
        private final String first, second;

        Texts(String[] watch, String[] above, String aid, String aidBrief, String moved, String... legend) {
            this(new String[]{"Front", "Rear", "Left", "Right"}, watch, above, aid, aidBrief, moved, legend);
        }

        Texts(String[] sides, String[] watch, String[] above, String aid, String aidBrief, String moved, String... legend) {
            this.sides = sides;
            this.watch = watch;
            this.above = above;
            this.aid = aid;
            this.aidBrief = aidBrief;
            this.moved = moved;
            this.legend = legend;
            int end = aid.startsWith(aidBrief) ? aid.indexOf(' ', aidBrief.length()) : -1;
            first = end < 0 ? "" : aid.substring(0, end);
            second = end < 0 ? aid : aid.substring(end + 1);
        }
    }

    /** Ready, because drawing must not need memory. */
    private static final String[] MORE = new String[100];
    private static final int BLACK = 0xFF000000, WHITE = 0xFFFFFFFF;
    // Numbers of the kept pictures, see Figures.
    private static final int OWN = 1, HALO = 100, POOL = 20, SHADOW = 23, PATCH = 24, COVER = 28, LOW = 29, FOOT = 30, SIGN = 50, PLATE = 1000;
    /** Of the lanes: dashes and the gaps between them, in metres. */
    private static final float DASH = 1.9f, DASH_STEP = 4.5f, LINE = 0.07f;
    /** The ground of a side that is not watched: from and to, in metres to the right and ahead. By the order of Place. */
    private static final float[][] HATCHED = {{-5.2f, 5.2f, 3.6f, 14}, {-5.2f, 5.2f, -14, -3.2f}, {-9.2f, -1.95f, -6.6f, 7.2f}, {1.95f, 9.2f, -6.6f, 7.2f}};
    private static final float HATCH_STEP = 1.15f, HATCH_WIDE = 0.34f;
    /** Around the blue light: so many metres wider, and how strong. */
    private static final float[] GLOW = {0.34f, 0.05f, 0.25f, 0.07f, 0.17f, 0.1f, 0.09f, 0.16f};
    /** Of a figure at a rough place. */
    private static final float SOFT = 0.7f;
    /** So much all others step back during an alert, and so much blue stays then. */
    private static final float OTHERS = 0.34f, BLUE_LEFT = 0.3f, BLUE = 0.78f;
    /** An edge without a line is made of so many steps. */
    private static final int SOFT_EDGE = 14;
    /** Where the picture of a shadow is half as dark, as a share of it. */
    private static final float SHADOW_EDGE = 0.575f;
    /** Words of the column at the size of the home screen: room inside of the plate, its height, and where its words begin. */
    private static final float PAD = 15, PLATE_HIGH = 196, PLATE_TOP = 16, PLATE_ROUND = 20, WORDS_FROM = 84;
    /** So near to the halo the mark below a sign is only a line, in metres. */
    private static final float CLOSE = 1.4f;

    static {
        for (int i = 0; i < MORE.length; i++) MORE[i] = "+" + i;
    }

    private final Texts texts;
    private final Figures figures;
    private final Words words = new Words(), second = new Words(), head = new Words(), above = new Words();
    private final Words[] off = {new Words(), new Words(), new Words(), new Words()};
    /** Corners of the two bands of an alert, for each side. */
    private final float[][] outer = new float[CarState.SIDES.length][], inner = new float[CarState.SIDES.length][];
    private final Things.Thing[] order = new Things.Thing[Seats.MOST * 2];
    private int ordered;
    private final float[] line = new float[4];
    private CarState.Say said = CarState.Say.NOTHING;
    private Place saidSide;
    private Palette look = Palette.GRAPHITE;

    CarDrawing(Texts texts, Figures figures) {
        this.texts = texts;
        this.figures = figures;
        for (Place p : CarState.SIDES) {
            outer[p.ordinal()] = new float[Halo.longer(p).length];
            inner[p.ordinal()] = new float[Halo.longer(p).length];
        }
    }

    /** @param theme its name in the launcher */
    void theme(String theme) {
        look = Palette.of(theme);
    }

    // --- The ground: all that stays the same for a while

    /** @param lines both lines of the own lane are seen */
    void ground(Pen p, Stage s, CarState state, boolean lines) {
        Eye e = s.eye;
        p.area(box(0, 0, s.width, s.height), Fade.line(0, 0, 0, s.height, new int[]{look.top, look.bottom}, 0, 1), 0);
        int field = Palette.mix(look.top, look.bottom, 0.5f);
        for (int side = -1; side <= 1; side += 2) {
            // Beside the road it goes over into the field without an edge.
            for (int i = 29; i >= 0; i--) p.area(strip(s, side * 5.7f, side * (5.9f + i * 0.2f), 0), Palette.mix(look.verge, field, Light.soft(i / 30f)), 0);
            p.area(strip(s, side * 5.4f, side * 5.56f, 0), 0xFF0E0E10, 0);
            p.area(strip(s, side * 5.52f, side * 5.86f, 0.1f), Palette.mix(look.verge, look.text, 0.16f), 0);
            p.area(strip(s, side * 5.52f, side * 5.585f, 0.1f), part(look.text, 0.34f), 0);
        }
        float[] road = strip(s, -Stage.EDGE, Stage.EDGE, 0);
        p.area(road, look.road, 0);
        p.area(road, Fade.round(e.x, e.y, 9 * s.metre, new int[]{look.light, part(look.light, 0.62f), part(look.light, 0)}, 0, 0.45f, 1), 0);
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 1; i < 6; i++) p.area(strip(s, side * (Stage.EDGE - i * 0.1f), side * Stage.EDGE, 0), part(BLACK, 0.045f), 0);
            p.area(strip(s, side * 5.02f, side * 5.15f, 0), part(look.dim, 0.62f), 0);
        }
        p.area(strip(s, -Stage.LANE, Stage.LANE, 0), part(WHITE, lines ? 0.045f : 0.022f), 0);
        lanes(p, s, lines);
        if (s.scale == Stage.Scale.BACK) back(p, s);
        if (!state.still) for (Place side : CarState.SIDES) if (!state.side(side).watch.watched()) hatch(p, s, side);
        float far = 64 * s.size;
        p.area(box(0, 0, s.width, far), Fade.line(0, 0, 0, far, new int[]{look.top, part(look.top, 0.72f), part(look.top, 0)}, 0, 0.3f, 1), 0);
        float low = s.height - 40 * s.size;
        p.area(box(0, low, s.width, s.height), Fade.line(0, low, 0, s.height, new int[]{part(look.bottom, 0), part(look.bottom, 0.75f)}, 0, 1), 0);
    }

    /** All along the drawn road, between two places aside. */
    private static float[] strip(Stage s, float x0, float x1, float z) {
        return flat(s.eye, x0, x1, s.from, s.to, z);
    }

    private static float[] flat(Eye e, float x0, float x1, float y0, float y1, float z) {
        return new float[]{e.x(x0, y0, z), e.y(y0, z), e.x(x0, y1, z), e.y(y1, z), e.x(x1, y1, z), e.y(y1, z), e.x(x1, y0, z), e.y(y0, z)};
    }

    /** Dashes at both sides of the own lane: clear when both lines are really seen. Beside the halo they are quiet, or there are two lines. */
    private void lanes(Pen p, Stage s, boolean seen) {
        for (int side = -1; side <= 1; side += 2) {
            float x = side * Stage.LANE;
            for (float y = 1.1f - 4 * DASH_STEP; y < s.to; y += DASH_STEP) {
                boolean beside = y + DASH > -3.6f && y < 4.4f;
                p.area(flat(s.eye, x - LINE, x + LINE, y, y + DASH, 0), part(look.text, (beside ? 0.16f : 0.5f) * (seen ? 1.25f : 0.8f)), 0);
            }
        }
    }

    /** The way straight back, as wide as the car. It says nothing about what lies there. */
    private void back(Pen p, Stage s) {
        float top = s.eye.y(-Stage.CAR_LONG, 0);
        float end = s.eye.y(-9, 0);
        p.area(flat(s.eye, -0.95f, 0.95f, -9, -Stage.CAR_LONG, 0), Fade.line(0, top, 0, end, new int[]{part(look.text, 0.2f), part(look.text, 0.07f),
                part(look.text, 0)}, 0, 0.45f, 1), 0);
        for (int side = -1; side <= 1; side += 2) {
            p.area(flat(s.eye, side * 0.95f - 0.035f, side * 0.95f + 0.035f, -9, -Stage.CAR_LONG, 0),
                    Fade.line(0, top, 0, end, new int[]{part(look.text, 0.6f), part(look.text, 0)}, 0, 1), 0);
        }
    }

    /** Slanting lines that lie on the road. Their ends fade, only the one at the own car is sharp. */
    private void hatch(Pen p, Stage s, Place side) {
        float[] z = HATCHED[side.ordinal()];
        Eye e = s.eye;
        float from = e.y(z[3], 0);
        float to = e.y(z[2], 0);
        boolean aside = Stage.aside(side);
        int[] c = aside ? new int[]{0, BLACK, BLACK, 0} : side == Place.FRONT ? new int[]{0, BLACK, BLACK, 0} : new int[]{0, BLACK, BLACK, BLACK};
        Fade along = Fade.line(0, from, 0, to, c, 0, aside ? 0.28f : side == Place.FRONT ? 0.35f : 0.08f, aside ? 0.72f : 0.9f, 1);
        if (!aside) {
            p.masked(along, q -> hatch(q, e, z));
            return;
        }
        float out = side == Place.LEFT ? z[0] : z[1];
        float in = side == Place.LEFT ? z[1] : z[0];
        Fade across = Fade.line(e.x(out, 0, 0), 0, e.x(in, 0, 0), 0, new int[]{0, BLACK, BLACK}, 0, 0.5f, 1);
        p.masked(across, q -> q.masked(along, r -> hatch(r, e, z)));
    }

    private void hatch(Pen p, Eye e, float[] z) {
        p.area(flat(e, z[0], z[1], z[2], z[3], 0), part(look.top, 0.66f), 0);
        int color = part(look.dim, 0.42f);
        for (float d = z[2] - z[1]; d < z[3] - z[0]; d += HATCH_STEP) {
            // The line y = x + d, as far as it is inside, and the same line a little farther on.
            float x0 = Math.max(z[0], z[2] - d);
            float x1 = Math.min(z[1], z[3] - d);
            float n0 = Math.max(z[0], z[2] - d - HATCH_WIDE);
            float n1 = Math.min(z[1], z[3] - d - HATCH_WIDE);
            if (x0 >= x1 || n0 >= n1) continue;
            p.area(new float[]{e.x(x0, x0 + d, 0), e.y(x0 + d, 0), e.x(x1, x1 + d, 0), e.y(x1 + d, 0), e.x(n1, n1 + d + HATCH_WIDE, 0),
                    e.y(n1 + d + HATCH_WIDE, 0), e.x(n0, n0 + d + HATCH_WIDE, 0), e.y(n0 + d + HATCH_WIDE, 0)}, color, 0);
        }
    }

    // --- What changes from one moment to the next

    void live(Pen p, Stage s, CarState state, Things things, Ring ring) {
        figures.begin(look, s);
        Light light = things.light;
        Things.Thing urgent = null;
        for (int i = 0; i < things.count; i++) if (light.about(things.all[i])) urgent = things.all[i];
        if (urgent != null) light(p, s, urgent, light);
        for (Place side : CarState.SIDES) halo(p, s, state, side, ring.shares[side.ordinal()], light);
        for (Place side : CarState.SIDES) if (light.sides[side.ordinal()] && light.any() > 0) swell(p, s, side, urgent, light);
        sort(things);
        for (int i = 0; i < ordered; i++) {
            Things.Thing t = order[i];
            if (t.patchPart > 0) patch(p, t);
            if (t.form.sign()) foot(p, s, t, light);
            else if (t.carried) body(p, t, light, false);
        }
        if (things.moved && !light.thing) foot(p, s, things.movedX, things.movedY, level(light), 1, false);
        int nearer = 0;
        for (; nearer < ordered && order[nearer].y - order[nearer].halfL >= -Stage.CAR_LONG; nearer++) solid(p, order[nearer], light);
        own(p, s, state.drive.back);
        for (; nearer < ordered; nearer++) solid(p, order[nearer], light);
        // Who is not protected by metal lies over the number, never below it.
        boolean again = false;
        for (Place side : CarState.SIDES) {
            int more = things.more[side.ordinal()];
            if (more == 0) continue;
            more(p, s, more, things.moreX[side.ordinal()], things.moreY[side.ordinal()]);
            again = true;
        }
        for (int i = 0; i < ordered; i++) if (order[i].form.sign()) post(p, s, order[i], light);
        // Nothing bigger covers a two-wheeler, not even one that is only expected, and nothing at all what the alert is about.
        for (int i = 0; i < ordered; i++) {
            if (!order[i].carried || order[i].form != Form.TWO || !again && !covered(s, i)) continue;
            body(p, order[i], light, false);
            again = true;
        }
        for (int i = 0; i < ordered; i++) {
            if (order[i] != urgent || urgent.form.sign() || urgent.form == Form.TWO || !covered(s, i)) continue;
            solid(p, urgent, light);
            again = true;
        }
        for (int i = 0; i < ordered; i++) {
            if (order[i].form == Form.TWO && order[i] != urgent && (again || covered(s, i))) solid(p, order[i], light);
        }
        for (int i = 0; i < ordered; i++) if (order[i] == urgent && urgent.form == Form.TWO && covered(s, i)) solid(p, urgent, light);
        cover(p, s);
        for (int i = 0; i < ordered; i++) if (order[i].form.sign() && order[i] != urgent) sign(p, s, order[i], light);
        if (urgent != null && urgent.form.sign()) sign(p, s, urgent, light);
        if (things.moved && !light.thing) {
            float x = s.eye.x(things.movedX, things.movedY, 0);
            float y = s.eye.y(things.movedY, 0);
            post(p, s, x, y, x, y - 1.5f * s.sign, s.sign, level(light), 1);
            disc(p, s, Form.MOVED, level(light), false, x, y - 1.5f * s.sign, s.sign * (1 + light.bigger), 1, 1);
        }
        if (s.column) column(p, s, state, light);
        else small(p, s, state, light);
    }

    private static int level(Light light) {
        return light.ended ? 0 : light.danger > 0 ? 2 : light.careful > 0 ? 1 : 0;
    }

    /** From far to near. */
    private void sort(Things things) {
        ordered = 0;
        for (int i = 0; i < things.count; i++) {
            Things.Thing t = things.all[i];
            int at = ordered++;
            for (; at > 0 && order[at - 1].y - order[at - 1].halfL < t.y - t.halfL; at--) order[at] = order[at - 1];
            order[at] = t;
        }
        for (int i = ordered; i < order.length && order[i] != null; i++) order[i] = null;
    }

    /** Whether something that is drawn later reaches over it. What is only expected lies on the road, below all others. */
    private boolean covered(Stage s, int at) {
        Things.Thing t = order[at];
        Eye e = s.eye;
        float more = Figures.bigger(s, t.form, t.y, t.wide);
        float l = e.x(t.x - t.halfW * more, t.y - t.halfL, 0);
        float r = e.x(t.x + t.halfW * more, t.y - t.halfL, 0);
        float top = e.y(t.y + t.halfL, t.form.high);
        float bottom = e.y(t.y - t.halfL, 0);
        if (over(e, l, top, r, bottom, 0, 0, Stage.CAR_WIDE, Stage.CAR_LONG, 1.42f) && t.y > -Stage.CAR_LONG) return true;
        for (int i = t.carried ? 0 : at + 1; i < ordered; i++) {
            Things.Thing o = order[i];
            if (!o.form.sign() && !o.carried && over(e, l, top, r, bottom, o.x, o.y, o.halfW, o.halfL, o.form.high)) return true;
        }
        return false;
    }

    private static boolean over(Eye e, float l, float t, float r, float b, float x, float y, float halfW, float halfL, float high) {
        return e.x(x - halfW, y - halfL, 0) < r + 4 && e.x(x + halfW, y - halfL, 0) > l - 4 && e.y(y + halfL, high) < b + 4 && e.y(y - halfL, 0) > t - 4;
    }

    // --- On the road

    private void own(Pen p, Stage s, boolean back) {
        int part = back ? OWN + 1 : OWN;
        Figures.Made m = figures.find(part);
        if (m == null) {
            Eye e = s.eye;
            float k = s.metre;
            m = figures.make(part, e.x(-1.5f, -2.4f, 0), e.y(2.4f, 1.5f) - 2, e.x(1.5f, -2.4f, 0), e.y(-2.4f, 0) + 0.4f * k, q -> {
                shade(q, e, 0, -0.06f, 1.97f, 4.5f);
                new Bodies(q, e, look, s.size).own(back);
            });
        }
        figures.put(p, m, 1);
    }

    /** The soft dark ground right at a body. */
    private static void shade(Pen p, Eye e, float x, float y, float wide, float along) {
        for (int i = SOFT_EDGE; i > 0; i--) {
            float more = 0.7f * i / SOFT_EDGE;
            p.area(rounded(e, x, y, wide / 2 - 0.2f + more, along / 2 - 0.2f + more, 0.3f + more), part(BLACK, soft(i)), 0);
        }
    }

    /** How strong each step of an edge has to be over those outside of it, so that all together grow evenly. */
    private static float soft(int step) {
        float before = 0.94f * Light.soft((SOFT_EDGE - step) / (float) SOFT_EDGE);
        return 1 - (1 - 0.94f * Light.soft((SOFT_EDGE - step + 1) / (float) SOFT_EDGE)) / (1 - before);
    }

    private static float[] rounded(Eye e, float x, float y, float halfW, float halfL, float round) {
        float[] c = corners(-halfW, -halfL, halfW, halfL, Math.min(round, halfW));
        for (int i = 0; i < c.length; i += 2) {
            float ahead = y + c[i + 1];
            c[i] = e.x(x + c[i], ahead, 0);
            c[i + 1] = e.y(ahead, 0);
        }
        return c;
    }

    private void halo(Pen p, Stage s, CarState state, Place side, float share, Light light) {
        Watch watch = state.side(side).watch;
        boolean on = state.still || watch.watched();
        int i = side.ordinal();
        // Under an alert there is nothing else.
        float there = light.sides[i] ? 1 - light.any() : 1;
        figures.put(p, band(s, side, on ? 0 : 1), 1);
        if (!state.still && on) figures.put(p, band(s, side, watch == Watch.PARTLY ? 3 : 2), BLUE * share * there * (1 - (1 - BLUE_LEFT) * light.others));
    }

    /** @param how 0 the groove, 1 the dots of a side that nobody watches, 2 the blue light, 3 the same in pieces */
    private Figures.Made band(Stage s, Place side, int how) {
        int part = HALO + side.ordinal() * 4 + how;
        Figures.Made m = figures.find(part);
        if (m != null) return m;
        Eye e = s.eye;
        float[] line = Halo.side(side);
        float[] all = Halo.band(e, line, 0.45f, 0);
        float l = Float.MAX_VALUE, t = Float.MAX_VALUE, r = 0, b = 0;
        for (int i = 0; i < all.length; i += 2) {
            l = Math.min(l, all[i]);
            r = Math.max(r, all[i]);
            t = Math.min(t, all[i + 1]);
            b = Math.max(b, all[i + 1]);
        }
        return figures.make(part, l - 2, t - 2, r + 2, b + 2, p -> {
            int n = line.length / 4;
            if (how < 2) p.area(Halo.band(e, line, 0.075f, 0), part(BLACK, 0.5f), 0);
            if (how == 0) p.area(Halo.band(e, line, 0, Halo.LIES), Palette.mix(look.tile, look.text, 0.3f), 0);
            if (how == 1) {
                int dots = Math.max(3, Math.round(n / 7.5f));
                for (int i = 0; i < dots; i++) {
                    int at = Math.round((i + 0.5f) / dots * (n - 1));
                    p.oval(e.x(line[4 * at], line[4 * at + 1], Halo.LIES), e.y(line[4 * at + 1], Halo.LIES), Math.max(1.5f, 4 * s.size),
                            Math.max(1.2f, 3.1f * s.size), look.dim, 0);
                }
            }
            if (how < 2) return;
            int blue = Palette.mix(look.blue, WHITE, 0.08f);
            if (how == 3) {
                int pieces = 5;
                for (int i = 0; i < pieces; i++) p.area(Halo.band(e, line, i * n / pieces + 1, n / pieces - 3, 0, Halo.LIES), blue, 0);
                return;
            }
            for (int i = 0; i < GLOW.length; i += 2) p.area(Halo.band(e, line, GLOW[i], 0), part(look.blue, GLOW[i + 1]), 0);
            p.area(Halo.band(e, line, 0, Halo.LIES), blue, 0);
        });
    }

    /** Light on the road under the thing that matters. */
    private void light(Pen p, Stage s, Things.Thing t, Light light) {
        boolean sign = t.form.sign();
        float wide = sign ? 1.9f : t.halfW + 1.5f;
        float along = sign ? 1.9f : t.halfL + 1.5f;
        for (int level = 1; level <= 2; level++) {
            float strength = (level == 1 ? light.careful : light.danger) * t.there;
            if (strength > 0) figures.lay(p, pool(level), t.x, t.y, wide, along, strength);
        }
    }

    private Figures.Made pool(int level) {
        Figures.Made m = figures.find(POOL + level);
        if (m != null) return m;
        int c = alert(level)[1];
        float r = Figures.LAID;
        return figures.make(POOL + level, -r, -r, r, r, p -> p.area(box(-r, -r, r, r), Fade.round(0, 0, r, new int[]{part(c, level == 2 ? 0.85f : 0.66f),
                part(c, level == 2 ? 0.42f : 0.3f), part(c, 0)}, 0, 0.45f, 1), 0));
    }

    /** The band of that side grows towards the thing, or evenly when nobody knows its place. */
    private void swell(Pen p, Stage s, Place side, Things.Thing t, Light light) {
        float[] line = Halo.longer(side);
        int n = line.length / 4;
        boolean known = t != null && (t.place == side || t.source.isEmpty() && one(light));
        float x = line[4 * (n / 2)];
        float y = line[4 * (n / 2) + 1];
        if (known) {
            float nearX = clamp(0, t.x - t.halfW, t.x + t.halfW);
            float nearY = clamp(0.3f, t.y - t.halfL, t.y + t.halfL);
            float least = Float.MAX_VALUE;
            for (int i = n / 4; i < n - n / 4; i++) {
                float dx = line[4 * i] - nearX;
                float dy = line[4 * i + 1] - nearY;
                if (dx * dx + dy * dy >= least) continue;
                least = dx * dx + dy * dy;
                x = line[4 * i];
                y = line[4 * i + 1];
            }
        }
        for (int level = 1; level <= 2; level++) {
            float strength = level == 1 ? light.careful : light.danger;
            if (strength <= 0.01f) continue;
            float grows = (level == 2 ? 0.72f : 0.46f) * (0.4f + 0.6f * strength);
            float wide = !known ? 9 : Stage.aside(side) ? 2.4f : level == 2 ? 2 : 1.7f;
            Halo.swell(s.eye, line, x, y, grows, wide, 0.08f, outer[side.ordinal()]);
            p.area(outer[side.ordinal()], part(0xFF0E0906, 0.9f * strength), 0);
            Halo.swell(s.eye, line, x, y, grows, wide, 0, inner[side.ordinal()]);
            int[] c = alert(level);
            p.area(inner[side.ordinal()], part(level == 2 ? Palette.mix(c[0], c[1], 0.72f) : c[1], strength), 0);
            if (level == 2) p.area(inner[side.ordinal()], part(Palette.RING, strength), 1.8f * s.size);
        }
    }

    private static boolean one(Light light) {
        int n = 0;
        for (boolean on : light.sides) if (on) n++;
        return n == 1;
    }

    // --- Vehicles and signs

    /** How bright it is, 0 to 1: less sure, farther and beside an alert is quieter, but it never gets lost. */
    private static float tone(Things.Thing t, Light light) {
        return light.about(t) ? 1 : clamp((t.tone - OTHERS * light.others) * (1 - (1 - SOFT) * t.softPart), 0.3f, 1);
    }

    private static float strength(Things.Thing t, Light light) {
        return t.carried ? t.strength : light.about(t) ? 1 : t.there;
    }

    private void solid(Pen p, Things.Thing t, Light light) {
        if (!t.form.sign() && !t.carried) body(p, t, light, true);
    }

    private void body(Pen p, Things.Thing t, Light light, boolean solid) {
        float strength = strength(t, light);
        float tone = tone(t, light);
        if (!solid) {
            figures.vehicle(p, t.form, t.x, t.y, t.wide, t.along, t.turn, 0, t.lost ? Figures.LOST : Figures.EXPECTED, false, false, 1, strength);
            return;
        }
        if (!t.openFront && !t.openRear) {
            boolean small = t.form == Form.TWO;
            figures.lay(p, shadow(), t.x, t.y - 0.06f, (t.halfW + 0.18f) / SHADOW_EDGE, (t.halfL + 0.2f) / SHADOW_EDGE, strength * (small ? 0.62f : 0.95f));
        }
        boolean about = light.about(t);
        float careful = about ? light.careful : 0;
        float danger = about ? light.danger : 0;
        // The one below only as long as it is seen.
        if (Math.max(careful, danger) < 1) ends(p, t, 0, tone, strength);
        if (careful > 0 && danger < 1) ends(p, t, 1, 1, strength * careful);
        if (danger > 0) ends(p, t, 2, 1, strength * danger);
        // An alert must not wait for its picture.
        if (!about && t.away < 4) {
            for (int level = 1; level <= 2; level++) {
                figures.prepare(t.form, t.x, t.y, t.wide, t.along, t.turn, level, Figures.SEEN, t.openFront, t.openRear);
            }
        }
    }

    private void ends(Pen p, Things.Thing t, int level, float tone, float strength) {
        if (t.closed < 1) figures.vehicle(p, t.form, t.x, t.y, t.wide, t.along, t.turn, level, Figures.SEEN, t.wasFront, t.wasRear, tone, strength);
        figures.vehicle(p, t.form, t.x, t.y, t.wide, t.along, t.turn, level, Figures.SEEN, t.openFront, t.openRear, tone, strength * t.closed);
    }

    private Figures.Made shadow() {
        Figures.Made m = figures.find(SHADOW);
        if (m != null) return m;
        float r = Figures.LAID;
        return figures.make(SHADOW, -r, -r, r, r, p -> {
            for (int i = SOFT_EDGE; i > 0; i--) {
                float half = r * (0.28f + 0.6f * i / SOFT_EDGE);
                p.box(-half, -half, half, half, r * (0.1f + 0.4f * i / SOFT_EDGE), part(BLACK, soft(i)), 0);
            }
        });
    }

    /** Its place is rough: it can be anywhere on this ground. */
    private void patch(Pen p, Things.Thing t) {
        Figures.Made m = figures.find(PATCH);
        float r = Figures.LAID;
        if (m == null) {
            m = figures.make(PATCH, -r, -r, r, r, q -> q.area(box(-r, -r, r, r), Fade.round(0, 0, r, new int[]{part(look.text, 0.2f), part(look.text, 0.16f),
                    part(look.text, 0)}, 0, 0.6f, 1), 0));
        }
        figures.lay(p, m, t.x, t.y, t.patchX, t.patchY, t.there * t.patchPart);
    }

    private void foot(Pen p, Stage s, Things.Thing t, Light light) {
        float strength = strength(t, light);
        boolean about = light.about(t);
        boolean close = Math.abs(t.x) < 1.45f + CLOSE && Math.abs(t.y - 0.34f) < 3.12f + CLOSE;
        if (!about || light.any() < 1) foot(p, s, t.x, t.y, 0, strength, false);
        if (about && light.careful > 0) foot(p, s, t.x, t.y, 1, light.careful, close);
        if (about && light.danger > 0) foot(p, s, t.x, t.y, 2, light.danger, close);
    }

    private void foot(Pen p, Stage s, float x, float y, int level, float strength, boolean thin) {
        int part = FOOT + level * 2 + (thin ? 1 : 0);
        Figures.Made m = figures.find(part);
        Eye e = s.eye;
        if (m == null) {
            float rx = e.metre(4) * (level == 2 ? 0.8f : level == 1 ? 0.6f : 0.4f);
            float ry = rx * (e.y(3.5f, 0) - e.y(4.5f, 0)) / e.metre(4);
            float room = rx * 1.5f + 4;
            m = figures.make(part, -room, -room, room, room, q -> Signs.foot(q, look, level, thin, rx, ry, s.size));
        }
        float near = e.metre(y) / e.metre(4);
        figures.put(p, m, e.x(x, y, 0), e.y(y, 0), near, 1, strength);
    }

    private void post(Pen p, Stage s, Things.Thing t, Light light) {
        float x = s.eye.x(t.x, t.y, 0);
        float y = s.eye.y(t.y, 0);
        post(p, s, x, y, x + t.lean, y - t.up, Posts.half(t, s, light), light.about(t) ? level(light) : 0, strength(t, light));
    }

    private void post(Pen p, Stage s, float x, float y, float toX, float toY, float r, int level, float strength) {
        line[0] = x;
        line[1] = y;
        line[2] = toX;
        line[3] = toY;
        p.area(line, part(BLACK, 0.5f * strength), r * 0.16f + 3 * s.size);
        p.area(line, part(level > 0 ? alert(level)[0] : Palette.mix(look.bright, WHITE, 0.35f), strength), Math.max(1.6f, r * 0.16f));
    }

    private void sign(Pen p, Stage s, Things.Thing t, Light light) {
        float x = s.eye.x(t.x, t.y, 0) + t.lean;
        float y = s.eye.y(t.y, 0) - t.up;
        float r = Posts.half(t, s, light);
        float strength = strength(t, light);
        boolean about = light.about(t);
        if (!about || light.any() < 1) disc(p, s, t.form, 0, t.carried, x, y, r, tone(t, light), strength);
        if (!about) return;
        if (light.careful > 0) disc(p, s, t.form, 1, false, x, y, r, 1, light.careful);
        if (light.danger > 0) disc(p, s, t.form, 2, false, x, y, r, 1, light.danger);
    }

    private void disc(Pen p, Stage s, Form f, int level, boolean broken, float x, float y, float r, float tone, float strength) {
        int part = SIGN + (f.ordinal() - Form.PERSON.ordinal()) * 8 + level * 2 + (broken ? 1 : 0);
        Figures.Made m = figures.find(part);
        float made = s.sign * (level == 2 ? 1.42f : level == 1 ? 1.2f : 1);
        if (m == null) {
            float room = made * Signs.ROOM;
            m = figures.make(part, -room, -room, room, room, q -> Signs.sign(q, look, f, level, broken, made));
        }
        figures.put(p, m, x, y, r / made, tone, strength);
    }

    /** What reaches over the upper edge, or into the band with the words, leaves softly. */
    private void cover(Pen p, Stage s) {
        Figures.Made m = figures.find(COVER);
        float high = 24 * s.size;
        if (m == null) {
            m = figures.make(COVER, 0, 0, s.width, high, q -> q.area(box(0, 0, s.width, high), Fade.line(0, 0, 0, high, new int[]{look.top, part(look.top, 0)},
                    0, 1), 0));
        }
        figures.put(p, m, 1);
        if (s.bottom >= s.height) return;
        m = figures.find(LOW);
        if (m == null) {
            float from = s.bottom - 14 * s.size;
            m = figures.make(LOW, 0, from, s.width, s.height, q -> q.area(box(0, from - 1, s.width, s.height), Fade.line(0, from, 0, s.bottom + 6 * s.size,
                    new int[]{part(look.bottom, 0), look.bottom}, 0, 1), 0));
        }
        figures.put(p, m, 1);
    }

    /** So many more were recognised at this side than are drawn. */
    private void more(Pen p, Stage s, int count, float x, float y) {
        String text = MORE[Math.min(count, MORE.length - 1)];
        float size = Math.max(s.least, 18 * s.size);
        float w = Math.max(21 * s.size, 1.1f * s.least);
        float h = 0.7f * size;
        float at = clamp(s.eye.x(x, y, 0), w + 2, s.width - w - 2);
        float middle = clamp(s.eye.y(y, 0), h + 2, s.bottom - h - 2);
        p.box(at - w, middle - h, at + w, middle + h, 0.6f * h, part(look.tile, 0.9f), 0);
        p.text(text, at - p.textWidth(text, size) / 2, middle, size, look.text);
    }

    // --- Words

    /** What the plate says. While the light of an alert goes, its words stay with it. */
    private float says(CarState state, Light light) {
        if (!state.say.alert.isEmpty()) {
            said = state.say;
            saidSide = null;
            boolean alarm = said.level.compareTo(AlertLevel.WARNING) >= 0;
            for (Place place : CarState.SIDES) if (alarm && state.side(place).level == said.level) saidSide = place;
            // From careful to danger the words change at once, or two texts would be mixed.
            return !alarm || light.ended || light.others >= 1 ? 1 : light.any();
        }
        return light.ended ? clamp((light.any() - 0.33f) / 0.67f, 0, 1) : 0;
    }

    private void column(Pen p, Stage s, CarState state, Light light) {
        float plate = says(state, light);
        float rest = state.say.alert.isEmpty() && !state.still && !state.silent() ? clamp(1 - 3 * light.any(), 0, 1) : 0;
        float end = PLATE_TOP * s.size;
        if (rest > 0) end = reminder(p, s, rest);
        float low = state.still || state.silent() ? s.height : labels(p, s, state);
        if (s.full && state.drive.stands() && rest == 1) legend(p, s, end, low);
        if (plate > 0.004f) plate(p, s, plate);
    }

    /** Radar can miss things. It has the place of the plate. */
    private float reminder(Pen p, Stage s, float strength) {
        float y = PLATE_TOP * s.size;
        float wide = s.columnWide;
        if (!texts.first.isEmpty()) {
            words.fit(p, texts.first, texts.first, wide, 23 * s.size, s.least, 3);
            y = words.left(p, s.columnX, y, part(look.dim, strength)) + 4 * s.size;
        }
        p.bold(true);
        second.fit(p, texts.second, texts.second, wide, 24 * s.size, s.least, 4);
        y = second.left(p, s.columnX, y, part(look.text, strength));
        p.bold(false);
        return y;
    }

    /** One below the other at the lower end of the column. @return the upper edge of them */
    private float labels(Pen p, Stage s, CarState state) {
        float y = s.height;
        y = label(p, s, state.side(Place.REAR), Place.REAR, y);
        y = label(p, s, state.side(Place.RIGHT), Place.RIGHT, y);
        y = label(p, s, state.side(Place.FRONT), Place.FRONT, y);
        y = label(p, s, state.side(Place.LEFT), Place.LEFT, y);
        if (!aboveLost(state)) return y;
        String text = texts.above[state.around.watch.ordinal()];
        float pad = 13 * s.size;
        above.fit(p, text, text, s.columnWide - 2 * pad, 21 * s.size, s.least, 2);
        float high = above.height() + 1.2f * pad;
        float wide = above.width + 2 * pad;
        tile(p, s, s.width - 16 * s.size - wide, y - gap(s, y) - high, wide, high);
        above.left(p, s.width - 16 * s.size - wide + pad, y - gap(s, y) - high + 0.6f * pad, look.text);
        return y - gap(s, y) - high;
    }

    private static float gap(Stage s, float y) {
        return (y == s.height ? 12 : 4) * s.size;
    }

    private float label(Pen p, Stage s, CarState.Side side, Place place, float y) {
        if (side.watch.watched()) return y;
        String text = texts.watch[side.watch.ordinal()];
        String name = texts.sides[place.ordinal()];
        float size = Math.max(s.least, 20 * s.size);
        float pad = 13 * s.size;
        float wide = Math.min(s.columnWide, Math.max(140 * s.size, Math.max(p.textWidth(text, size), p.textWidth(name, size) + 40 * s.size) + 2 * pad));
        float high = 2 * 1.1f * size + 0.6f * pad;
        float top = y - gap(s, y) - high;
        float l = s.width - 16 * s.size - wide;
        tile(p, s, l, top, wide, high);
        float first = top + 0.3f * pad + 0.55f * size;
        p.bold(true);
        p.text(name, l + pad, first, size, look.text);
        p.bold(false);
        p.text(text, l + pad, first + 1.1f * size, size, look.text);
        Signs.camera(p, l + wide - 27 * s.size, first + s.size, 12 * s.size, look.text, Palette.mix(look.tile, BLACK, 0.2f));
        return top;
    }

    private void tile(Pen p, Stage s, float l, float t, float wide, float high) {
        float round = 14 * s.size;
        p.box(l, t + 2 * s.size, l + wide, t + high + 2 * s.size, round, part(BLACK, 0.4f), 0);
        p.box(l, t, l + wide, t + high, round, Palette.mix(look.tile, BLACK, 0.2f), 0);
        p.box(l, t, l + wide, t + high, round, part(look.dim, 0.6f), 1.5f * s.size);
    }

    /** The view from above is lost, and each side has a camera of its own, so nothing else would say it. */
    private static boolean aboveLost(CarState state) {
        if (!state.around.camera || state.around.watch == Watch.YES) return false;
        for (Place place : CarState.SIDES) if (!state.side(place).camera) return false;
        return true;
    }

    /** How urgent it is, the thing and its side. The tile is a kept picture, its words are drawn. */
    private void plate(Pen p, Stage s, float strength) {
        float u = s.size;
        int level = said.level == AlertLevel.DANGER ? 2 : said.level == AlertLevel.WARNING ? 1 : 0;
        int ink = level == 2 ? Palette.INK : look.text;
        float room = s.columnWide - 2 * PAD * u;
        float x = s.columnX + PAD * u;
        p.bold(true);
        words.fit(p, said.what, said.what, room, 42 * u, 27 * u, s.least, 3);
        head.fit(p, said.word, said.word, room - 61 * u, 37 * u, s.least, 1);
        p.bold(false);
        boolean side = !said.side.isEmpty();
        // Never bigger than the thing.
        if (side) second.fit(p, said.side, said.side, room, Math.max(s.least, Math.min(34 * u, words.size)), s.least, 1);
        float block = words.height() + (side ? second.height() : 0);
        int more = (int) Math.ceil(Math.max(0, block - (PLATE_HIGH - WORDS_FROM - 8) * u));
        Figures.Made m = tile(s, level, saidSide, more);
        figures.put(p, m, strength);
        p.bold(true);
        head.left(p, x + 61 * u, (PLATE_TOP + 42) * u - head.height() / 2, part(level == 2 ? Palette.INK : level == 1 ? alert(1)[0] : look.text, strength));
        float y = WORDS_FROM * u + PLATE_TOP * u + Math.max(0, ((PLATE_HIGH - WORDS_FROM - 8) * u + more - block) / 2);
        y = words.left(p, x, y, part(ink, strength));
        p.bold(false);
        if (side) second.left(p, x, y, part(ink, strength));
    }

    private Figures.Made tile(Stage s, int level, Place side, int more) {
        int part = PLATE + level * 8 + (side == null ? 4 : side.ordinal()) + more * 32;
        Figures.Made m = figures.find(part);
        if (m != null) return m;
        float u = s.size;
        float l = s.columnX;
        float t = PLATE_TOP * u;
        float r = l + s.columnWide;
        float b = t + PLATE_HIGH * u + more;
        int[] c = alert(level);
        int edge = level == 2 ? Palette.RING : level == 1 ? c[1] : part(look.dim, 0.6f);
        return figures.make(part, l - 14 * u, t - 9 * u, Math.min(s.width, r + 14 * u), b + 19 * u, p -> {
            for (int i = SOFT_EDGE; i > 0; i--) {
                float far = 13 * u * i / SOFT_EDGE;
                p.box(l - far, t - far + 5 * u, r + far, b + far + 5 * u, PLATE_ROUND * u + far, part(BLACK, 0.07f), 0);
            }
            int[] body = level == 2 ? new int[]{Palette.mix(c[0], c[1], 0.42f), Palette.mix(c[0], c[1], 0.85f)}
                    : level == 1 ? new int[]{Palette.mix(look.dark, c[1], 0.2f), Palette.mix(look.dark, c[1], 0.1f)}
                    : new int[]{Palette.mix(look.tile, WHITE, 0.08f), look.tile};
            p.area(corners(l, t, r, b, PLATE_ROUND * u), Fade.line(0, t, 0, b, body, 0, 1), 0);
            float line = (level == 2 ? 4 : level == 1 ? 3 : 1.5f) * u;
            p.box(l + line / 2, t + line / 2, r - line / 2, b - line / 2, PLATE_ROUND * u - line / 2, edge, line);
            int badge = level == 2 ? Palette.INK : level == 1 ? c[1] : look.dim;
            Signs.badge(p, l + (PAD + 25) * u, t + 42 * u, 25 * u, side, level == 2, badge, level == 2 ? c[0] : Palette.INK);
            p.box(l + PAD * u, t + 82 * u, r - PAD * u, t + 83.5f * u, 0, level == 2 ? part(Palette.INK, 0.3f) : part(level == 1 ? c[1] : look.dim, 0.36f), 0);
        });
    }

    private static int[] alert(int level) {
        return Palette.alert(level == 2 ? AlertLevel.DANGER : AlertLevel.WARNING);
    }

    /** Only on the whole screen, only while the car stands. */
    private void legend(Pen p, Stage s, float from, float to) {
        float size = Math.max(s.least, 17 * s.size);
        float step = 1.9f * size;
        int n = texts.legend.length;
        float y = to - 20 * s.size - (n - 0.5f) * step;
        if (y - step < from) return;
        float half = 13 * s.size;
        float x = s.columnX + half;
        for (int i = 0; i < n; i++, y += step) {
            float h = 0.34f * step;
            if (i == 0) p.box(x - half, y - h, x + half, y + h, 6 * s.size, look.bright, 0);
            else if (i == 1) for (int k = 0; k < 4; k++) dash(p, s, x, y, half, h, k);
            else if (i == 2) for (int k = 4; k > 0; k--) p.oval(x, y, half * (0.6f + 0.2f * k), h * (0.6f + 0.2f * k), part(look.text, 0.07f), 0);
            else p.box(x - half, y - 2.5f * s.size, x + half, y + 2.5f * s.size, 2.5f * s.size, look.blue, 0);
            p.text(texts.legend[i], x + half + 14 * s.size, y, size, look.dim);
        }
    }

    /** One corner of a broken outline. */
    private void dash(Pen p, Stage s, float x, float y, float w, float h, int corner) {
        float wayX = corner % 2 == 0 ? -1 : 1;
        float wayY = corner < 2 ? -1 : 1;
        line[0] = x + wayX * w;
        line[1] = y + wayY * h;
        line[2] = x + wayX * w * 0.45f;
        line[3] = line[1];
        p.area(line, look.dim, 2.2f * s.size);
        line[2] = line[0];
        line[3] = y + wayY * h * 0.5f;
        p.area(line, look.dim, 2.2f * s.size);
    }

    // --- Words on a small or upright surface

    private void small(Pen p, Stage s, CarState state, Light light) {
        if (!state.still && !state.silent()) {
            for (Place side : CarState.SIDES) notWatched(p, s, state.side(side), side);
            if (aboveLost(state)) {
                String text = texts.above[state.around.watch.ordinal()];
                above.fit(p, text, text, Math.min(s.width - 0.7f * s.least, 7 * s.least), Math.max(s.least, 18 * s.size), s.least, 2);
                sentence(p, s, above, s.eye.x, s.eye.y);
            }
        }
        if (s.bottom >= s.height) return;
        float plate = says(state, light);
        if (state.say.alert.isEmpty() && !state.still && !state.silent()) {
            float rest = clamp(1 - 3 * light.any(), 0, 1);
            // The words of an alert that goes use the same object, and fitting both in each frame would need memory.
            if (rest > 0) {
                words.fit(p, texts.aid, texts.aidBrief, s.width - s.least, Math.max(s.least, 18 * s.size), s.least, s.height - s.bottom >= 2.3f * s.least ? 2 : 1);
                words.draw(p, s.width / 2f, (s.bottom + s.height) / 2, part(look.dim, rest));
            }
        }
        if (plate > 0.004f) strip(p, s, state.moved(), plate);
    }

    private void sentence(Pen p, Stage s, Words w, float x, float y) {
        float half = w.width / 2 + 0.3f * s.least;
        float high = w.height() / 2 + 0.1f * s.least;
        x = clamp(x, half + 1, s.width - half - 1);
        y = clamp(y, high + 1, s.bottom - high - 1);
        p.box(x - half, y - high, x + half, y + high, 6, part(look.top, 0.88f), 0);
        w.draw(p, x, y, look.text);
    }

    /** At that side of the car, on its hatching. */
    private void notWatched(Pen p, Stage s, CarState.Side side, Place place) {
        // The plate names the thing of the alert, and its figure needs the room.
        if (side.watch.watched() || side.urgent) return;
        String text = texts.watch[side.watch.ordinal()];
        float size = Math.max(s.least, 18 * s.size);
        Words w = off[place.ordinal()];
        float x = s.eye.x;
        float y = place == Place.FRONT ? s.eye.y(7.5f, 0) : s.eye.y(-5.6f, 0);
        if (Stage.aside(place)) {
            float car = Stage.CAR_WIDE * s.metre + 4;
            float room = Math.max(3.2f * s.least, s.width / 2f - car - 0.6f * s.least - 2);
            w.fit(p, text, text, room, size, s.least, 2);
            x += (place == Place.LEFT ? -1 : 1) * Math.max(car + w.width / 2 + 0.3f * s.least, 3.4f * s.metre);
            y = s.eye.y(0, 0);
        } else {
            w.fit(p, text, text, s.width - 2 * s.least, size, s.least, 1);
        }
        sentence(p, s, w, x, y);
    }

    /** The plate in the band: the whole sentence in one or two lines. */
    private void strip(Pen p, Stage s, boolean moved, float strength) {
        int level = said.level == AlertLevel.DANGER ? 2 : said.level == AlertLevel.WARNING ? 1 : 0;
        float band = s.height - s.bottom - 2;
        float high = Math.min(band, Math.max(50 * s.size, 1.4f * s.least));
        float r = saidSide == null || s.width < 300 ? 0 : 0.36f * high;
        float pad = Math.min(s.text, Math.max(0.6f * s.least, 0.046f * s.width));
        // On a little surface there is no room for the side, but its light shows it.
        String brief = s.little && moved ? texts.moved : said.alertBrief;
        float badge = r > 0 ? 2 * r + 0.4f * pad : 0;
        words.fit(p, said.alert, brief, s.width - 2 * pad - badge - 4, s.text, s.least, 2);
        // A second line may cover a little of the road: a cut alert would be worse.
        high = Math.max(high, words.height() + 0.2f * s.least);
        float middle = Math.min((s.bottom + s.height) / 2, s.height - 1 - high / 2);
        float half = Math.min(s.width / 2f - 2, (words.width + badge) / 2 + pad);
        float x = s.width / 2f;
        float round = Math.min(high / 2, 13 * s.size);
        int[] c = alert(level);
        p.box(x - half, middle - high / 2, x + half, middle + high / 2, round, part(level == 2 ? Palette.mix(c[0], c[1], 0.62f)
                : level == 1 ? Palette.mix(look.dark, c[1], 0.15f) : look.tile, strength), 0);
        float line = level == 2 ? 2.5f : level == 1 ? 2.2f : 1;
        p.box(x - half, middle - high / 2, x + half, middle + high / 2, round, part(level == 2 ? Palette.RING : level == 1 ? c[1] : look.dim, strength), line);
        int ink = level == 2 ? Palette.INK : look.text;
        if (r > 0) {
            Signs.badge(p, x - half + pad + r, middle, r, saidSide, level == 2, part(level == 2 ? Palette.INK : c[1], strength), part(level == 2 ? c[0] : Palette.INK, strength));
        }
        words.draw(p, x + badge / 2, middle, part(ink, strength));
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
        float x = s.width / 2f;
        float middle = s.height / 2f;
        float round = Math.max(8, 13 * s.size);
        int amber = Palette.alert(AlertLevel.WARNING)[1];
        p.box(x - width / 2 - pad, middle - height / 2 - pad, x + width / 2 + pad, middle + height / 2 + pad, round, look.bottom, 0);
        if (lost) {
            p.box(x - width / 2 - pad, middle - height / 2 - pad, x + width / 2 + pad, middle + height / 2 + pad, round, amber, Math.max(3, 3 * s.size));
        }
        float at = middle - height / 2;
        if (lost) Signs.camera(p, x, at + sign * 0.42f, sign * 0.34f, amber, look.bottom);
        words.draw(p, x, at + sign + words.height() / 2, look.text);
        if (two) second.draw(p, x, middle + height / 2 - second.height() / 2, look.dim);
    }

    // --- Forms

    private static int part(int color, float part) {
        return Palette.part(color, part);
    }

    private static float clamp(float v, float least, float most) {
        return Math.max(least, Math.min(most, v));
    }

    private static float[] box(float l, float t, float r, float b) {
        return new float[]{l, t, r, t, r, b, l, b};
    }

    private static float[] corners(float l, float t, float r, float b, float round) {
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
