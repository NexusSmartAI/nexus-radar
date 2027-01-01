/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.core.source.Place;

import java.util.ArrayList;
import java.util.List;

/**
 * Four slim bands that lie on the road around the own car, one for each side: where Radar has looked, and where an alert is. Each is
 * a row of points in metres with the direction outwards. No Android classes.
 */
final class Halo {
    /** Half its width and half its length, how far it lies ahead because the bonnet hides the first metre, and its round corners. */
    private static final float WIDE = 1.45f, LONG = 3.12f, AHEAD = 0.34f, ROUND = 1.2f;
    /** Between two sides, and between two points. */
    private static final float GAP = 0.3f, STEP = 0.1f;
    /** An alert reaches so far over the ends of its side. */
    private static final int OVER = 9;
    /** Both ends of a band are round over so many points. */
    private static final float ENDS = 2.2f;
    /** So high it lies over its shadow. */
    static final float LIES = 0.03f;

    /** x, y and the way outwards, four numbers for each point; by the order of Place. */
    private static final float[][] SIDES = new float[4][];
    private static final float[][] LONGER = new float[4][];

    static {
        List<float[]> all = new ArrayList<>();
        line(all, 0, LONG, WIDE - ROUND, LONG, 0, 1);
        arc(all, WIDE - ROUND, LONG - ROUND, 90);
        line(all, WIDE, LONG - ROUND, WIDE, ROUND - LONG, 1, 0);
        arc(all, WIDE - ROUND, ROUND - LONG, 0);
        line(all, WIDE - ROUND, -LONG, ROUND - WIDE, -LONG, 0, -1);
        arc(all, ROUND - WIDE, ROUND - LONG, -90);
        line(all, -WIDE, ROUND - LONG, -WIDE, LONG - ROUND, -1, 0);
        arc(all, ROUND - WIDE, LONG - ROUND, 180);
        line(all, ROUND - WIDE, LONG, 0, LONG, 0, 1);
        int n = all.size();
        for (Place p : CarState.SIDES) {
            int first = -1;
            int count = 0;
            for (int i = 0; i < n; i++) {
                if (side(all.get(i)) != p) continue;
                count++;
                if (side(all.get((i + n - 1) % n)) != p) first = i;
            }
            SIDES[p.ordinal()] = part(all, first, count);
            LONGER[p.ordinal()] = part(all, first - OVER + n, count + 2 * OVER);
        }
    }

    private Halo() {
    }

    private static void line(List<float[]> all, float x0, float y0, float x1, float y1, float outX, float outY) {
        int n = (int) Math.ceil(Math.hypot(x1 - x0, y1 - y0) / STEP);
        for (int i = 0; i < n; i++) all.add(new float[]{x0 + (x1 - x0) * i / n, y0 + (y1 - y0) * i / n, outX, outY});
    }

    private static void arc(List<float[]> all, float x, float y, float from) {
        int n = (int) Math.ceil(ROUND * Math.PI / 2 / STEP);
        for (int i = 0; i < n; i++) {
            double at = Math.toRadians(from - 90.0 * i / n);
            float c = (float) Math.cos(at);
            float s = (float) Math.sin(at);
            all.add(new float[]{x + ROUND * c, y + ROUND * s, c, s});
        }
    }

    /** Null in the gap between two of them. */
    private static Place side(float[] p) {
        float dx = Math.abs(p[0]) - WIDE + ROUND;
        float dy = Math.abs(p[1]) - LONG + ROUND;
        double at = (dx <= 0 ? 90 : dy <= 0 ? 0 : Math.toDegrees(Math.atan2(dy, dx))) - 20;
        double gap = Math.toDegrees(GAP / ROUND) / 2;
        if (Math.abs(at) <= gap) return null;
        return at > 0 ? p[1] > 0 ? Place.FRONT : Place.REAR : p[0] > 0 ? Place.RIGHT : Place.LEFT;
    }

    private static float[] part(List<float[]> all, int from, int count) {
        float[] c = new float[4 * count];
        for (int i = 0; i < count; i++) {
            float[] p = all.get((from + i) % all.size());
            c[4 * i] = p[0];
            c[4 * i + 1] = p[1] + AHEAD;
            c[4 * i + 2] = p[2];
            c[4 * i + 3] = p[3];
        }
        return c;
    }

    static float[] side(Place p) {
        return SIDES[p.ordinal()];
    }

    /** The same side for an alert, which covers the gaps too. */
    static float[] longer(Place p) {
        return LONGER[p.ordinal()];
    }

    /** Across the view a band looks thinner, so it is a little wider there. In metres from its middle line. */
    private static float half(float outY) {
        return 0.1f + 0.055f * Math.abs(outY);
    }

    /** The corners of a whole band on the screen. Needs memory. @param more metres wider on both sides */
    static float[] band(Eye e, float[] side, float more, float z) {
        return band(e, side, 0, side.length / 4, more, z);
    }

    /** Only so many of its points. */
    static float[] band(Eye e, float[] side, int from, int count, float more, float z) {
        float[] out = new float[4 * count];
        for (int i = 0; i < count; i++) {
            float half = (half(side[4 * (from + i) + 3]) + more) * round(i, count);
            put(e, side, from + i, half, half, z, out, i, count);
        }
        return out;
    }

    private static float round(int i, int count) {
        float in = 1 - Math.min(1, Math.min(i, count - 1 - i) / ENDS);
        return Math.max(0.15f, (float) Math.sqrt(1 - in * in));
    }

    private static void put(Eye e, float[] side, int at, float inner, float outer, float z, float[] out, int i, int count) {
        float x = side[4 * at];
        float y = side[4 * at + 1];
        float ox = side[4 * at + 2];
        float oy = side[4 * at + 3];
        out[2 * i] = e.x(x + ox * outer, y + oy * outer, z);
        out[2 * i + 1] = e.y(y + oy * outer, z);
        int back = 2 * count - 1 - i;
        out[2 * back] = e.x(x - ox * inner, y - oy * inner, z);
        out[2 * back + 1] = e.y(y - oy * inner, z);
    }

    /**
     * Of an alert: it swells outwards towards the thing that matters.
     *
     * @param nearest the place on it that is nearest to the thing, in metres
     * @param grows   metres at that place. @param wide over so many metres
     * @param out     two numbers for each point of both edges
     */
    static void swell(Eye e, float[] side, float nearestX, float nearestY, float grows, float wide, float more, float[] out) {
        int n = side.length / 4;
        for (int i = 0; i < n; i++) {
            float dx = side[4 * i] - nearestX;
            float dy = side[4 * i + 1] - nearestY;
            double near = 0.35 + 0.65 * Math.exp(-(dx * dx + dy * dy) / (2 * wide * wide));
            double ends = Math.pow(Math.max(0, Math.sin(Math.PI * i / (n - 1))), 0.7);
            float half = half(side[4 * i + 3]) + more;
            float round = round(i, n);
            put(e, side, i, half * round, (half + (float) (grows * near * ends)) * round, LIES, out, i, n);
        }
    }
}
