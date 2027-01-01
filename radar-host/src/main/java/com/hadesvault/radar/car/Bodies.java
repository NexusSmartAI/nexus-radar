/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import java.util.Arrays;
import java.util.Comparator;

/**
 * Draws vehicles as solid bodies on the road, lit from above and behind, for {@link Figures}, which keeps them as pictures. Slow.
 * One object for one picture. All numbers are metres. No Android classes.
 */
final class Bodies {
    /** In pixels: the lines around a careful and a dangerous one, from the outside in. */
    private static final float[] CAREFUL = {4.6f, 3, 1}, DANGER = {7, 5, 1.8f};
    /** So that a two-wheeler never melts into what is behind it. */
    private static final float DARK_LINE = 2.8f;
    private static final int WHITE = 0xFFFFFFFF, BLACK = 0xFF000000;
    /** Points of one round corner. */
    private static final int ROUND = 8;

    private final Pen p;
    private final Eye e;
    private final Palette look;
    /** Of the lines, for the size of the surface. */
    private final float size;
    // Its colours.
    private int body, side, glass, tyre, rim;
    /** Not 0 while only its outline is drawn: in this colour and so many pixels wider. */
    private int only;
    private float grow;
    /** Its front is towards us: then all is turned around this place. */
    private boolean turned;
    private float middle;
    /** All corners that were drawn, for the outline of one that is not seen. Null while nobody needs them. */
    private float[] seen;
    private int count;

    Bodies(Pen p, Eye e, Palette look, float size) {
        this.p = p;
        this.e = e;
        this.look = look;
        this.size = size;
    }

    // --- Parts

    /** A rectangle with round corners seen from above: x, y and the way outwards, from the right front corner on against the clock. */
    private static float[] round(float x, float y0, float y1, float wide, float r) {
        r = Math.max(0.01f, Math.min(r, Math.min(wide / 2, (y1 - y0) / 2)));
        float[] c = new float[16 * ROUND];
        for (int i = 0; i < 4 * ROUND; i++) {
            int corner = i / ROUND;
            double at = (corner + (i % ROUND) / (ROUND - 1.0)) * Math.PI / 2;
            float cos = (float) Math.cos(at);
            float sin = (float) Math.sin(at);
            c[4 * i] = (corner == 0 || corner == 3 ? x + wide / 2 - r : x - wide / 2 + r) + r * cos;
            c[4 * i + 1] = (corner < 2 ? y1 - r : y0 + r) + r * sin;
            c[4 * i + 2] = cos;
            c[4 * i + 3] = sin;
        }
        return c;
    }

    private float[] flat(float[] round, float z) {
        float[] c = new float[round.length / 2];
        for (int i = 0; i < c.length / 2; i++) {
            c[2 * i] = e.x(round[4 * i], round[4 * i + 1], z);
            c[2 * i + 1] = e.y(round[4 * i + 1], z);
        }
        return c;
    }

    private void fill(float[] c, int color) {
        note(c);
        if (only == 0) {
            p.area(c, color, 0);
            return;
        }
        p.area(c, only, 0);
        p.area(c, only, 2 * grow);
    }

    private void fill(float[] c, int upper, int lower) {
        float top = Float.MAX_VALUE;
        float bottom = -Float.MAX_VALUE;
        for (int i = 1; i < c.length; i += 2) {
            top = Math.min(top, c[i]);
            bottom = Math.max(bottom, c[i]);
        }
        // On a low one nobody sees the change.
        if (only != 0 || upper == lower || bottom - top < 4) {
            fill(c, Palette.mix(upper, lower, 0.5f));
            return;
        }
        note(c);
        p.area(c, Fade.line(0, top, 0, bottom, new int[]{upper, lower}, 0, 1), 0);
    }

    private void note(float[] c) {
        if (seen == null) return;
        if (count + c.length > seen.length) seen = Arrays.copyOf(seen, 2 * (count + c.length));
        System.arraycopy(c, 0, seen, count, c.length);
        count += c.length;
    }

    private void line(float x0, float y0, float z0, float x1, float y1, float z1, float wide, int color) {
        if (turned) {
            y0 = 2 * middle - y0;
            y1 = 2 * middle - y1;
        }
        float[] c = {e.x(x0, y0, z0), e.y(y0, z0), e.x(x1, y1, z1), e.y(y1, z1)};
        float w = wide * e.metre(middle);
        note(c);
        p.area(c, only == 0 ? color : only, only == 0 ? w : w + 2 * grow);
    }

    /** A flat piece: four corners with x, y and z each. */
    private void pane(int color, float... c) {
        float[] to = new float[c.length / 3 * 2];
        for (int i = 0; i < to.length / 2; i++) {
            float y = turned ? 2 * middle - c[3 * i + 1] : c[3 * i + 1];
            to[2 * i] = e.x(c[3 * i], y, c[3 * i + 2]);
            to[2 * i + 1] = e.y(y, c[3 * i + 2]);
        }
        fill(to, color);
    }

    /** How one block differs from a plain one. */
    private static final class Cut {
        /** Its upper edge is set in so far at the sides, at the rear and at the front. */
        float sides, rear, front;
        /** Brightness of the line around its top, and of the lower edge of its sides. */
        float rim = 0.5f, low = 0.9f;
        /** 0 for the colour of the body. */
        int side;

        static Cut in(float sides, float rear, float front, float rim) {
            Cut c = new Cut();
            c.sides = sides;
            c.rear = rear;
            c.front = front;
            c.rim = rim;
            return c;
        }

        static Cut plain(float rim) {
            return in(0, 0, 0, rim);
        }

        Cut of(int side, float low) {
            this.side = side;
            this.low = low;
            return this;
        }
    }

    /** A block with round corners: the sides that can be seen, and its top. */
    private void block(float x, float y0, float y1, float wide, float r, float z0, float z1, int color, Cut cut) {
        float rear = cut.rear;
        float front = cut.front;
        if (turned) {
            float end = 2 * middle - y0;
            y0 = 2 * middle - y1;
            y1 = end;
            rear = cut.front;
            front = cut.rear;
        }
        float[] a = round(x, y0, y1, wide, r);
        float[] b = round(x, y0 + rear, y1 - front, wide - 2 * cut.sides, Math.max(0.05f, r - cut.sides * 0.6f));
        int n = a.length / 4;
        int sides = cut.side == 0 ? side : cut.side;
        for (int i = 0; i < n; i++) {
            int k = (i + 1) % n;
            float nx = a[4 * i + 2] + a[4 * k + 2];
            float ny = a[4 * i + 3] + a[4 * k + 3];
            if (i % ROUND == ROUND - 1) {
                nx = a[4 * k + 1] - a[4 * i + 1];
                ny = a[4 * i] - a[4 * k];
            }
            float all = (float) Math.hypot(nx, ny);
            if (all < 1e-6f) continue;
            nx /= all;
            ny /= all;
            float slope = (Math.abs(nx) * cut.sides + (ny < 0 ? -ny * rear : ny * front)) / Math.max(0.05f, z1 - z0);
            if (nx * -a[4 * i] + ny * (Eye.BACK - a[4 * i + 1]) + slope * (Eye.HIGH - z1) <= 0) continue;
            float light = Math.min(1, 0.8f + 0.11f * Math.max(0, -ny) - 0.03f * Math.abs(nx) + 0.1f * Math.max(0, Math.min(1, slope)));
            float[] c = {e.x(a[4 * i], a[4 * i + 1], z0), e.y(a[4 * i + 1], z0), e.x(a[4 * k], a[4 * k + 1], z0), e.y(a[4 * k + 1], z0),
                    e.x(b[4 * k], b[4 * k + 1], z1), e.y(b[4 * k + 1], z1), e.x(b[4 * i], b[4 * i + 1], z1), e.y(b[4 * i + 1], z1)};
            int upper = Palette.dull(sides, light);
            int lower = Palette.dull(sides, light * cut.low);
            // Or the ground shows between two pieces.
            if (only == 0) p.area(c, Palette.mix(upper, lower, 0.5f), 0.8f);
            fill(c, upper, lower);
        }
        float[] top = flat(b, z1);
        fill(top, color, Palette.dull(color, 0.94f));
        if (cut.rim > 0 && only == 0) p.area(top, Palette.part(rim, cut.rim), 1.2f * size);
    }

    private void wheel(float x, float y, float wide, float along, float high) {
        block(x, y - along / 2, y + along / 2, wide, 0.08f, 0, high, tyre, Cut.plain(0).of(tyre, 0.9f));
    }

    // --- Whole vehicles

    private void colors(int level, float far) {
        boolean calm = level == 0;
        int[] c = ALERTS[level];
        body = calm ? Palette.mix(Palette.mix(look.bright, WHITE, 0.06f), Palette.mix(look.bright, look.shade, 0.22f), far) : Palette.mix(c[0], c[1], 0.3f);
        side = calm ? body : c[1];
        glass = calm ? Palette.mix(look.dark, look.shade, 0.3f) : Palette.mix(Palette.INK, c[1], 0.25f);
        tyre = calm ? 0xFF0D0D0F : Palette.INK;
        rim = calm ? WHITE : 0xFFFFF4E4;
    }

    private static final int[][] ALERTS = {null, Palette.alert(com.hadesvault.radar.core.feature.AlertLevel.WARNING),
            Palette.alert(com.hadesvault.radar.core.feature.AlertLevel.DANGER)};

    private void form(Form f, float x, float y, float w, float l, int turn, int level) {
        middle = y;
        turned = turn == 180;
        if (turn == 90 || turn == 270) {
            across(f, x, y, w, l, turn == 90 ? 1 : -1);
            return;
        }
        float y0 = y - l / 2;
        float y1 = y + l / 2;
        switch (f) {
            case TWO: two(x, y, y0, y1, w, level); break;
            case THREE: three(x, y0, y1, w); break;
            case LONG: big(x, y0, y1, w, level); break;
            default: car(x, y, y0, y1, w, l, level);
        }
    }

    private void car(float x, float y, float y0, float y1, float w, float l, int level) {
        for (int s = 1; s >= -1; s -= 2) for (int t = 1; t >= -1; t -= 2) wheel(x + s * (w / 2 - 0.13f), y + t * 0.3f * l, 0.24f, 0.66f, 0.5f);
        block(x, y0, y1, w, 0.5f, 0.2f, 0.66f, body, Cut.plain(0));
        block(x, y0 + 0.02f, y1 - 0.02f, w - 0.03f, 0.5f, 0.66f, 0.82f, body, Cut.in(0.1f, 0.1f, 0.14f, 0.42f));
        block(x, y0 + 0.42f, y1 - 1.12f, w * 0.86f, 0.36f, 0.82f, 1.3f, body, Cut.in(0.17f, 0.5f, 0.72f, 0.6f).of(glass, 0.95f));
        lamps(x, y0, y1, w, 0.27f, 0.43f, 0.56f, 0.68f, level);
    }

    /** Dark ones at the rear. Only who comes towards us shows light ones. */
    private void lamps(float x, float y0, float y1, float w, float in, float out, float low, float high, int level) {
        int color = level > 0 ? Palette.INK : turned ? 0xFFF2F4F7 : Palette.mix(look.dark, look.shade, 0.35f);
        for (int s = -1; s <= 1; s += 2) {
            if (turned) {
                pane(color, x + s * w * in, y1 + 0.005f, high, x + s * w * out, y1 - 0.1f, high, x + s * w * out, y1 - 0.1f, low, x + s * w * in, y1 + 0.005f, low);
            } else {
                pane(color, x + s * w * in, y0 - 0.005f, high, x + s * w * out, y0 + 0.1f, high, x + s * w * out, y0 + 0.1f, low, x + s * w * in, y0 - 0.005f, low);
            }
        }
    }

    private void three(float x, float y0, float y1, float w) {
        for (int s = -1; s <= 1; s += 2) wheel(x + s * (w / 2 - 0.1f), y0 + 0.5f, 0.18f, 0.5f, 0.46f);
        wheel(x, y1 - 0.3f, 0.16f, 0.5f, 0.46f);
        block(x, y0, y1 - 0.1f, w, 0.42f, 0.2f, 0.72f, body, Cut.in(0, 0, 0.35f, 0.3f));
        block(x, y0 + 0.06f, y1 - 0.45f, w * 0.94f, 0.34f, 0.72f, 1.24f, body, Cut.in(0.05f, 0.05f, 0.3f, 0).of(glass, 0.9f));
        block(x, y0 + 0.02f, y1 - 0.62f, w * 0.96f, 0.34f, 1.24f, 1.4f, body, Cut.in(0.08f, 0.08f, 0.08f, 0.6f));
        if (!turned) {
            pane(body, x - w * 0.45f, y0 + 0.02f, 0.86f, x + w * 0.45f, y0 + 0.02f, 0.86f, x + w * 0.45f, y0 + 0.02f, 0.72f, x - w * 0.45f, y0 + 0.02f, 0.72f);
        }
    }

    private void two(float x, float y, float y0, float y1, float w, int level) {
        wheel(x, y1 - 0.36f, 0.2f, 0.66f, 0.62f);
        block(x, y0 + 0.36f, y1 - 0.3f, w * 0.34f, 0.14f, 0.4f, 0.78f, body, Cut.in(0.02f, 0.05f, 0.2f, 0.35f));
        // The rear wheel is a little lighter than the road.
        int wheel = level > 0 ? Palette.INK : Palette.mix(look.dark, look.shade, 0.28f);
        block(x, y0, y0 + 0.66f, 0.24f, 0.1f, 0, 0.62f, wheel, Cut.plain(0.5f).of(wheel, 0.9f));
        block(x, y0 + 0.2f, y0 + 0.5f, w * 0.34f, 0.1f, 0.62f, 0.82f, body, Cut.plain(0.5f));
        float bar = y + 0.36f;
        line(x - w * 0.48f, bar, 0.84f, x + w * 0.48f, bar, 0.84f, 0.13f, Palette.dull(body, 0.88f));
        for (int s = -1; s <= 1; s += 2) line(x + s * w * 0.2f, y - 0.3f, 0.74f, x + s * w * 0.33f, y + 0.06f, 0.5f, 0.22f, Palette.dull(side, 0.74f));
        for (int s = -1; s <= 1; s += 2) line(x + s * w * 0.26f, y + 0.06f, 1.08f, x + s * w * 0.43f, bar - 0.04f, 0.87f, 0.18f, Palette.dull(side, 0.86f));
        block(x, y - 0.56f, y + 0.24f, w * 0.62f, 0.26f, 0.7f, 1.2f, body, Cut.in(0.06f, 0.24f, 0.04f, 0.45f));
        head(x, y + 0.16f, 1.36f, level);
    }

    private void head(float x, float y, float z, int level) {
        if (turned) y = 2 * middle - y;
        float r = e.metre(y) * 0.215f;
        float cx = e.x(x, y, z);
        float cy = e.y(y, z);
        note(new float[]{cx - r, cy, cx + r, cy, cx, cy - r});
        if (only != 0) {
            p.circle(cx, cy, r + grow, only, 0);
            return;
        }
        p.circle(cx, cy, r + 1.2f * size, level > 0 ? Palette.INK : Palette.part(BLACK, 0.55f), 0);
        p.area(ring(cx, cy, r), Fade.round(cx - r * 0.3f, cy - r * 0.4f, r * 1.3f, new int[]{Palette.mix(body, WHITE, 0.8f),
                level > 0 ? Palette.mix(body, side, 0.1f) : Palette.dull(body, 0.9f)}, 0, 1), 0);
    }

    private static float[] ring(float x, float y, float r) {
        float[] c = new float[48];
        for (int i = 0; i < 24; i++) {
            c[2 * i] = x + r * (float) Math.cos(i * Math.PI / 12);
            c[2 * i + 1] = y + r * (float) Math.sin(i * Math.PI / 12);
        }
        return c;
    }

    private void big(float x, float y0, float y1, float w, int level) {
        float in = Math.min(1.9f, (y1 - y0) * 0.24f);
        for (int s = -1; s <= 1; s += 2) {
            wheel(x + s * (w / 2 - 0.16f), y0 + in, 0.3f, 0.95f, 0.5f);
            wheel(x + s * (w / 2 - 0.16f), y1 - in, 0.3f, 0.95f, 0.5f);
        }
        int paint = level > 0 ? body : Palette.dull(body, 0.97f);
        block(x, y0, y1, w, 0.3f, 0.24f, 1.05f, paint, Cut.plain(0));
        block(x, y0, y1, w, 0.3f, 1.05f, 1.5f, paint, Cut.plain(0).of(glass, 1));
        block(x, y0, y1, w, 0.3f, 1.5f, 1.75f, paint, Cut.in(0.07f, 0.07f, 0.07f, 0.55f));
        if (!turned) {
            int post = Palette.dull(side, level > 0 ? 0.9f : 0.84f);
            for (int s = -1; s <= 1; s += 2) {
                pane(post, x + s * w * 0.5f, y0 + 0.25f, 1.5f, x + s * w * 0.5f, y0 + 0.25f, 1.05f, x + s * w * 0.36f, y0 - 0.005f, 1.05f,
                        x + s * w * 0.36f, y0 - 0.005f, 1.5f);
            }
        }
        lamps(x, y0, y1, w, 0.3f, 0.43f, 0.46f, 0.62f, level);
        if (only == 0) p.area(flat(round(x, y0 + 0.55f, y1 - 0.55f, w * 0.66f, 0.2f), 1.75f), Palette.part(BLACK, 0.16f), 1.4f * size);
    }

    /** Across the own way, seen from its side. @param w along the own way. @param way 1 to the right */
    private void across(Form f, float x, float y, float w, float l, int way) {
        float y0 = y - w / 2;
        float y1 = y + w / 2;
        if (f == Form.TWO) {
            int wheel = Palette.mix(look.dark, look.shade, 0.28f);
            for (int s = -1; s <= 1; s += 2) {
                block(x + s * (l / 2 - 0.3f), y - 0.1f, y + 0.1f, 0.58f, 0.1f, 0, 0.58f, wheel, Cut.in(0.14f, 0, 0, 0.5f).of(wheel, 0.9f));
            }
            block(x, y - 0.14f, y + 0.14f, l * 0.56f, 0.1f, 0.4f, 0.78f, body, Cut.in(0.1f, 0.02f, 0.02f, 0.35f));
            block(x - way * 0.1f, y - 0.24f, y + 0.24f, 0.56f, 0.2f, 0.7f, 1.2f, body, Cut.in(0.08f, 0.05f, 0.05f, 0.45f));
            head(x + way * 0.1f, y, 1.36f, 0);
            return;
        }
        float cabin = f == Form.LONG ? 1 : f == Form.THREE ? 0.72f : 0.56f;
        float high = f == Form.LONG ? 1.05f : 0.8f;
        for (int s = -1; s <= 1; s += 2) wheel(x + s * l * 0.32f, y0 + 0.13f, 0.66f, 0.24f, 0.5f);
        block(x, y0, y1, l, 0.4f, 0.2f, high, body, Cut.in(0.05f, 0.05f, 0.05f, 0.42f));
        float back = f == Form.LONG ? 0 : way * l * 0.06f;
        block(x - back, y0 + 0.06f, y1 - 0.06f, l * cabin, 0.3f, high, f.high, body, Cut.in(f == Form.LONG ? 0.07f : 0.4f, 0.12f, 0.12f, 0.6f).of(glass, 0.95f));
    }

    // --- What is kept as a picture

    /**
     * @param level 0 grey, 1 careful, 2 danger: the same body of another colour, with lines around it
     * @param far   0 near and bright, 1 far
     */
    void vehicle(Form f, float x, float y, float w, float l, int turn, int level, float far, boolean openFront, boolean openRear) {
        if (!openFront && !openRear) {
            whole(f, x, y, w, l, turn, level, far);
            return;
        }
        // The end that nobody has seen yet fades away.
        float top = e.y(y + l / 2, f.high);
        float bottom = e.y(y - l / 2, 0);
        int[] c = {openFront ? 0 : BLACK, openFront ? 0 : BLACK, openFront ? 0x4D000000 : BLACK, BLACK, BLACK, openRear ? 0x4D000000 : BLACK,
                openRear ? 0 : BLACK, openRear ? 0 : BLACK};
        boolean both = openFront && openRear;
        p.masked(Fade.line(0, top, 0, bottom, c, 0, 0.06f, both ? 0.2f : 0.3f, both ? 0.42f : openFront ? 0.55f : 0.4f, both ? 0.58f : openRear ? 0.45f : 0.6f,
                both ? 0.8f : 0.7f, 0.94f, 1), q -> new Bodies(q, e, look, size).whole(f, x, y, w, l, turn, level, far));
    }

    private void whole(Form f, float x, float y, float w, float l, int turn, int level, float far) {
        colors(level, far);
        if (level > 0) {
            float[] lines = level == 2 ? DANGER : CAREFUL;
            line(f, x, y, w, l, turn, level, Palette.INK, lines[0] * size);
            line(f, x, y, w, l, turn, level, level == 2 ? Palette.RING : Palette.mix(ALERTS[1][0], WHITE, 0.2f), lines[1] * size);
            line(f, x, y, w, l, turn, level, Palette.INK, lines[2] * size);
        } else if (f == Form.TWO) {
            line(f, x, y, w, l, turn, level, 0xFF0D0D0F, DARK_LINE * size);
        }
        form(f, x, y, w, l, turn, level);
    }

    private void line(Form f, float x, float y, float w, float l, int turn, int level, int color, float wide) {
        only = color;
        grow = wide;
        form(f, x, y, w, l, turn, level);
        only = 0;
    }

    /** Not seen now, only expected there: a broken line on the road. */
    void expected(float x, float y, float w, float l, float on) {
        float[] c = flat(round(x, y - l / 2, y + l / 2, w, 0.5f), 0);
        p.area(c, Palette.part(look.night, 0.45f), 0);
        broken(c, on);
    }

    /** It was there when this side was watched last: a faint body inside of a broken line. */
    void lost(Form f, float x, float y, float w, float l, int turn, float on) {
        colors(0, 0);
        seen = new float[2048];
        form(f, x, y, w, l, turn, 0);
        float[] c = hull(seen, count);
        seen = null;
        p.area(c, Palette.mix(look.night, look.road, 0.3f), 0);
        int dark = Palette.mix(look.night, look.road, 0.3f);
        body = side = Palette.mix(dark, body, 0.35f);
        glass = Palette.mix(dark, glass, 0.35f);
        tyre = dark;
        rim = Palette.mix(dark, rim, 0.35f);
        form(f, x, y, w, l, turn, 0);
        broken(c, on);
    }

    /** With a dark edge, because it can lie over a light vehicle. */
    private void broken(float[] c, float on) {
        p.area(c, Palette.part(look.night, 0.9f), 5 * size);
        p.dashes(c, Palette.mix(look.dim, look.text, 0.2f), 2.5f * size, on * size, 0.76f * on * size);
    }

    /** The smallest form without a dent around all of these points. */
    private static float[] hull(float[] c, int count) {
        float[][] all = new float[count / 2][];
        for (int i = 0; i < all.length; i++) all[i] = new float[]{c[2 * i], c[2 * i + 1]};
        Arrays.sort(all, Comparator.<float[]>comparingDouble(a -> a[0]).thenComparingDouble(a -> a[1]));
        float[][] h = new float[2 * all.length + 1][];
        int n = 0;
        for (int way = 0; way < 2; way++) {
            int start = n;
            for (int i = 0; i < all.length; i++) {
                float[] q = all[way == 0 ? i : all.length - 1 - i];
                while (n >= start + 2 && (h[n - 1][0] - h[n - 2][0]) * (q[1] - h[n - 2][1]) <= (h[n - 1][1] - h[n - 2][1]) * (q[0] - h[n - 2][0])) n--;
                h[n++] = q;
            }
            n--;
        }
        float[] out = new float[2 * n];
        for (int i = 0; i < n; i++) {
            out[2 * i] = h[i][0];
            out[2 * i + 1] = h[i][1];
        }
        return out;
    }

    // --- The own car

    private void own(float[] c, int... colors) {
        float top = Float.MAX_VALUE;
        float bottom = -Float.MAX_VALUE;
        for (int i = 1; i < c.length; i += 2) {
            top = Math.min(top, c[i]);
            bottom = Math.max(bottom, c[i]);
        }
        float[] at = new float[colors.length];
        for (int i = 0; i < at.length; i++) at[i] = (float) i / (at.length - 1);
        p.area(c, Fade.line(0, top, 0, bottom, colors, at), 0);
    }

    private static float[] both(float[] a, float[] b) {
        float[] c = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, c, a.length, b.length);
        return hull(c, c.length);
    }

    /** The only white one. @param back its white lamps are on */
    void own(boolean back) {
        float w = 1.85f;
        float y0 = -2.2f;
        float y1 = 2.2f;
        float k = e.metre(0);
        for (int s = -1; s <= 1; s += 2) {
            for (float y : new float[]{-1.4f, 1.35f}) {
                float[] r = round(s * 0.8f, y - 0.36f, y + 0.36f, 0.26f, 0.1f);
                p.area(both(flat(r, 0.02f), flat(r, 0.5f)), 0xFF0C0D10, 0);
            }
        }
        float[] low = flat(round(0, y0 + 0.1f, y1 - 0.1f, w - 0.14f, 0.5f), 0.2f);
        float[] belt = flat(round(0, y0, y1, w, 0.6f), 0.5f);
        float[] edge = flat(round(0, y0 + 0.03f, y1 - 0.06f, w - 0.04f, 0.6f), 0.74f);
        float[] deck = flat(round(0, y0 + 0.16f, y1 - 0.24f, w - 0.26f, 0.5f), 0.86f);
        p.area(both(low, belt), Fade.line(0, e.y(y0, 0.5f), 0, e.y(y0, 0.2f), new int[]{0xFFA9AEB8, 0xFF3C4048}, 0, 1), 0);
        p.area(both(belt, edge), Fade.line(0, e.y(y0, 0.74f), 0, e.y(y0, 0.5f), new int[]{0xFFE3E6EB, 0xFFB9BEC8}, 0, 1), 0);
        own(both(edge, deck), WHITE, 0xFFF6F8FA, 0xFFF3F5F8, 0xFFDFE3E9);
        own(deck, WHITE, 0xFFECEFF3, 0xFFF6F7F9);
        // No red lamps: red is only for danger.
        for (int s = -1; s <= 1; s += 2) {
            pane(0xFF7C818C, s * 0.46f, y0, 0.68f, s * 0.83f, y0 + 0.12f, 0.7f, s * 0.85f, y0 + 0.12f, 0.55f, s * 0.48f, y0, 0.54f);
            if (back) pane(WHITE, s * 0.36f, y0, 0.68f, s * 0.6f, y0 + 0.03f, 0.69f, s * 0.61f, y0 + 0.03f, 0.55f, s * 0.37f, y0, 0.54f);
        }
        pane(0xFF8D929C, -0.27f, y0, 0.62f, 0.27f, y0, 0.62f, 0.26f, y0, 0.47f, -0.26f, y0, 0.47f);
        for (int s = -1; s <= 1; s += 2) {
            p.area(new float[]{e.x(s * 0.52f, 1.08f, 0.88f), e.y(1.08f, 0.88f), e.x(s * 0.42f, 1.88f, 0.86f), e.y(1.88f, 0.86f)}, 0x8C78808E,
                    Math.max(1, k * 0.025f));
            p.oval(e.x(s * 0.6f, 1.9f, 0.82f), e.y(1.9f, 0.82f), k * 0.17f, k * 0.05f, 0xFFCFE4FF, 0);
            p.oval(e.x(s * 1.02f, 0.72f, 0.92f), e.y(0.72f, 0.92f), k * 0.14f, k * 0.085f, 0xFFDFE3EA, 0);
        }
        float[] foot = flat(round(0, -1.72f, 1.02f, w * 0.83f, 0.42f), 0.86f);
        float[] roof = flat(round(0, -1.02f, 0.28f, w * 0.66f, 0.3f), 1.36f);
        own(both(foot, roof), 0xFF2B313A, 0xFF14171C, 0xFF262B33);
        float[][] posts = {{-1.56f, 0.69f, -0.92f, 0.53f}, {0.9f, 0.67f, 0.2f, 0.54f}};
        for (int s = -1; s <= 1; s += 2) {
            for (float[] c : posts) {
                p.area(new float[]{e.x(s * c[1], c[0], 0.88f), e.y(c[0], 0.88f), e.x(s * c[3], c[2], 1.34f), e.y(c[2], 1.34f)}, 0xFFEEF1F5, k * 0.095f);
            }
        }
        p.area(both(roof, flat(round(0, -0.98f, 0.24f, w * 0.62f, 0.28f), 1.42f)), 0xFFCFD4DC, 0);
        own(flat(round(0, -0.96f, 0.22f, w * 0.6f, 0.26f), 1.42f), WHITE, 0xFFEEF0F4);
        pane(Palette.part(WHITE, 0.1f), -0.5f, -1.5f, 0.93f, -0.1f, -1.5f, 0.93f, 0.02f, -1.08f, 1.28f, -0.34f, -1.08f, 1.28f);
    }
}
