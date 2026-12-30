/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.core.source.Place;

/**
 * Where everything stands, for one size. The middle of the own car is 0, 0, the front is up, and the unit is the one of
 * {@link Shape}. Below the picture is a band for the words, so that they never cover what is behind the car.
 * No Android classes.
 */
final class Stage {
    /** The own car is drawn a little bigger than the others. */
    static final float CAR = 1.18f;
    static final float CAR_SIDE = 85;
    static final float CAR_END = 146;
    /** Half the width of the own lane. */
    static final float LANE = 152;
    /** So much has to fit, in units. */
    private static final float WIDE = 440;
    private static final float HIGH = 640;
    private static final float HIGH_IN_LITTLE = 540;
    private static final float LITTLE = 260;
    /** The light of a side reaches so far; where the road is drawn in metres, to the edge. */
    private static final float DEEPEST = 340;
    private static final float DEEPEST_SIDE = 420;
    private static final float EDGE = 6;
    /** With places in metres: half the width of the own lane, 1.85 m. The own car is smaller there, because the road needs room. */
    static final float HALF = 127;
    private static final float WIDE_METRES = 755;
    private static final float HIGH_METRES = 960;
    private static final float HIGH_METRES_IN_LITTLE = 760;
    /** True to scale up to here, and so much has to fit: along the road from the end of the car, and aside from its middle. Metres. */
    private static final float ALONG = 2, ALONG_MOST = 20, ASIDE = 3.7f, ASIDE_MOST = 12;
    /** Of the lenses, in the order of Place: front, rear, left, right. */
    private static final float[] LENS_X = {0, 0, -79, 79};
    private static final float[] LENS_Y = {-140, 141, -29, -29};

    /** In pixels, or whatever the surface counts. */
    final int width;
    final int height;
    /** Pixels for one unit. */
    final float unit;
    /** The own car, in pixels. */
    final float x;
    final float y;
    // The edges of the picture in units. The band reaches from bottom to end.
    final float left;
    final float top;
    final float right;
    final float bottom;
    final float end;
    /** Sizes of texts in units. */
    final float text;
    final float least;
    /** Smallest side of a symbol. */
    final float plate;
    /** So small that a seen object is only its symbol. */
    final boolean little;
    /** The road is drawn in metres, and here is how; else null. */
    final Press along, aside;
    private final float deepest, deepestAside;
    /** The ground that a camera at this place watches: the lens and two far corners. Rough, because no camera tells it. */
    private final float[][] cones = new float[4][];

    /** @param leastText in pixels; no text is smaller. @param words whether there is a band */
    Stage(int width, int height, float leastText, boolean words) {
        this(width, height, leastText, words, false);
    }

    /** @param metres for things with a place in metres */
    Stage(int width, int height, float leastText, boolean words, boolean metres) {
        this.width = width;
        this.height = height;
        float size = Math.max(leastText, Math.min(34, Math.min(width, height) * 0.055f));
        float band = !words ? 0 : height < LITTLE ? leastText * 1.5f : Math.max(size * 1.9f, leastText * 2.7f);
        band = Math.min(band, height * 0.4f);
        float high = height - band;
        float usual = Math.min(width / WIDE, high / (high < LITTLE ? HIGH_IN_LITTLE : HIGH));
        little = usual < 0.42f;
        unit = !metres ? usual : Math.min(width / WIDE_METRES, high / (little ? HIGH_METRES_IN_LITTLE : HIGH_METRES));
        x = width / 2f;
        y = high / 2;
        right = x / unit;
        left = -right;
        bottom = y / unit;
        top = -bottom;
        end = (height - y) / unit;
        text = size / unit;
        least = leastText / unit;
        deepest = metres ? high / unit : DEEPEST;
        deepestAside = metres ? width / unit : DEEPEST_SIDE;
        along = metres ? new Press(ALONG, ALONG_MOST, bottom - CAR_END - 10) : null;
        aside = metres ? new Press(ASIDE, ASIDE_MOST, right - 40) : null;
        plate = Math.max(70, Math.min(26, height * 0.17f) / unit);
        front(Place.FRONT, -1, 0.955f);
        front(Place.REAR, 1, 1.36f);
        side(Place.LEFT, -1);
        side(Place.RIGHT, 1);
    }

    private void front(Place p, int way, float slope) {
        float from = lensY(p);
        float deep = Math.min(deepest, bottom - Math.abs(from));
        float half = Math.min(slope * deep, right - EDGE);
        cones[p.ordinal()] = new float[]{0, from, -half, from + way * deep, half, from + way * deep};
    }

    private void side(Place p, int way) {
        float x = lensX(p);
        float y = lensY(p);
        float deep = Math.min(deepestAside, right - Math.abs(x) - EDGE);
        float up = Math.min(y - top - EDGE, Math.max(0.645f * deep, 120));
        float down = Math.min(bottom - y - EDGE, Math.max(0.75f * deep, 145));
        cones[p.ordinal()] = new float[]{x, y, x + way * deep, y - up, x + way * deep, y + down};
    }

    static float lensX(Place p) {
        return LENS_X[p.ordinal()];
    }

    static float lensY(Place p) {
        return LENS_Y[p.ordinal()];
    }

    /** Lens, far corner on the left or above, far corner on the right or below; x and y in turn. */
    float[] cone(Place p) {
        return cones[p.ordinal()];
    }

    /** The same, a little smaller at the edge of the picture, so that a wide line around it is seen as a whole. */
    float[] edge(Place p) {
        float[] c = cones[p.ordinal()].clone();
        if (aside(p)) return c;
        c[3] += p == Place.FRONT ? EDGE : -EDGE;
        c[5] = c[3];
        return c;
    }

    static boolean aside(Place p) {
        return p == Place.LEFT || p == Place.RIGHT;
    }

    /** From the lens to the far side. */
    float depth(Place p) {
        float[] c = cone(p);
        return aside(p) ? Math.abs(c[2] - c[0]) : Math.abs(c[3] - c[1]);
    }

    /** From the lens to one of the edges of the watched ground, at this distance. @param way -1 left or above, 1 right or below */
    float half(Place p, float away, int way) {
        float[] c = cone(p);
        int far = way < 0 ? 2 : 4;
        float half = aside(p) ? Math.abs(c[far + 1] - c[1]) : Math.abs(c[far] - c[0]);
        return half * away / depth(p);
    }

    /** The middle of the free ground at this side. */
    float middleX(Place p) {
        return aside(p) ? (p == Place.LEFT ? -1 : 1) * (CAR_SIDE + Math.min(right, CAR_SIDE + deepestAside)) / 2 : 0;
    }

    float middleY(Place p) {
        return aside(p) ? 0 : (p == Place.FRONT ? -1 : 1) * (CAR_END + Math.min(bottom, CAR_END + deepest)) / 2;
    }
}
