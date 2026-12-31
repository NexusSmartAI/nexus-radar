/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.core.source.Place;

/**
 * Where everything stands, for one size and one scale, in pixels: the own car, the ring around it with one arc for each view, and
 * the band for the words below, so that they never cover what is behind the car. The front is up. The ring stays where it is when
 * the scale changes. No Android classes.
 */
final class Stage {
    /** How many pixels a metre has, and how far the own car stands below the middle of the ring, both for the usual card. */
    enum Scale {
        /** Standing and slow. */
        NEAR(24, 13, 1.6f),
        ROAD(20, 27, 1.75f),
        /** Reversing: most of the room is behind the car. */
        BACK(27, -97, 1.6f);

        final float metre;
        final float down;
        /** Half the width of a lane, in metres. */
        final float lane;

        Scale(float metre, float down, float lane) {
            this.metre = metre;
            this.down = down;
            this.lane = lane;
        }
    }

    /** Which scale is shown. It changes seldom: the driver has to find everything again each time. */
    static final class Choice {
        private static final float ROAD_KMH = 30, NEAR_KMH = 22;
        private static final long HOLD_MS = 5000;
        private Scale now;
        private long sinceMs;
        /** When another scale can come without anything new, else never. */
        long dueMs = Long.MAX_VALUE;

        /** Within one step no speed changes the scale. */
        static int step(float kmh) {
            return kmh >= ROAD_KMH ? 2 : kmh < NEAR_KMH ? 0 : 1;
        }

        /** @param kmh NaN when not known */
        Scale of(boolean back, float kmh, long ms) {
            Scale to = back ? Scale.BACK : kmh >= ROAD_KMH || now == Scale.ROAD && !(kmh < NEAR_KMH) ? Scale.ROAD : Scale.NEAR;
            // Whoever drives backwards cannot wait.
            boolean waits = now != null && to != now && to != Scale.BACK && ms - sinceMs < HOLD_MS;
            dueMs = waits ? sinceMs + HOLD_MS : Long.MAX_VALUE;
            if (waits) return now;
            if (to != now) sinceMs = ms;
            now = to;
            return to;
        }
    }

    /** The own car, half of it in metres, with its mirrors. */
    static final float CAR_LONG = 2.14f, CAR_WIDE = 1.02f;
    /** Of the lenses, in metres from the middle of the car to the right and ahead, in the order of Place: front, rear, left, right. */
    private static final float[] LENS_X = {0, 0, -0.98f, 0.98f}, LENS_Y = {2.12f, -2.12f, 0.36f, 0.36f};
    /** The arc of each view, in the same order: its middle, 0 = right and 90 = down, and half of it. */
    private static final float[] MIDDLE = {-90, 90, 180, 0}, HALF = {31, 31, 37, 37};
    private static final float[] MIDDLE_BACK = {-90, 90, 188, -8}, HALF_BACK = {20, 48, 28, 28};
    /** The card on the home screen of the launcher, and the whole screen. The drawing was made for these two. */
    private static final float CARD_W = 520, CARD_H = 392, FULL_W = 1280, FULL_H = 720;
    private static final float FULL_FROM_W = 800, FULL_FROM_H = 480;
    /** The whole screen has more room, so it shows a little more of the road, not only bigger cars. */
    private static final float FULL_METRE = 0.838f;
    /** Below this height there is one line of words at most. */
    private static final float LOW = 260;

    final int width;
    final int height;
    final Scale scale;
    /** Pixels for one metre. */
    final float metre;
    /** How much bigger or smaller than on the card all lines, signs and words are. */
    final float size;
    /** The middle of the own car. */
    final float x;
    final float y;
    /** The ring. */
    final float ringX, ringY, ringRx, ringRy;
    final float ringWidth;
    /** The band for words reaches from here to the lower edge; the same as the height without one. */
    final float bottom;
    /** Sizes of texts. */
    final float text;
    final float least;
    /** So big that there is room for the explanation of the signs. */
    final boolean full;
    /** So small that a view which is not watched has room for its words only. */
    final boolean little;
    /** How far from the end of the car, and from its middle to the side, something is drawn that is so many metres away. */
    final Press ahead, behind, aside;

    /** @param leastText in pixels; no text is smaller. @param words whether there is a band */
    Stage(int width, int height, float leastText, boolean words, Scale scale) {
        this.width = width;
        this.height = height;
        this.scale = scale;
        least = leastText;
        full = width >= FULL_FROM_W && height >= FULL_FROM_H;
        size = full ? Math.min(width / FULL_W, height / FULL_H) : Math.min(width / CARD_W, height / CARD_H);
        little = !full && size < 0.6f && height < LOW;
        float top = (full ? 39 : 11) * size;
        float band = !words ? 0 : full ? 87 * size : height < LOW ? leastText * 1.5f : Math.max(52 * size, leastText * 2.7f);
        band = Math.min(band, height * 0.4f);
        bottom = height - band;
        float end = full ? words ? bottom : height - top : bottom - (words ? 15 : 11) * size;
        float rx = width / 2f - (full ? 80 : 14) * size;
        float ry = (end - top) / 2;
        ringRx = Math.min(rx, ry * 1.9f);
        ringRy = Math.min(ry, rx * 1.25f);
        ringX = width / 2f;
        ringY = (top + end) / 2;
        ringWidth = full ? 7 * size : Math.max(3, 5 * size);
        // Of the usual card: 157 is half the height of its ring, 170 a little more than half of its width.
        metre = scale.metre * Math.min(ringRy / 157, ringRx / 170) * (full ? FULL_METRE : 1);
        x = ringX;
        y = ringY + scale.down * ringRy / 157;
        text = Math.max(leastText, 24 * size);
        float side = (ringRx - 0.4f * metre) / metre;
        ahead = new Press(y - CAR_LONG * metre - (ringY - ringRy), metre, 20);
        behind = new Press(ringY + ringRy - y - CAR_LONG * metre, metre, 20);
        aside = new Press(side * metre, metre, 14);
    }

    /** The middle of the arc of this view, in degrees: 0 = right, 90 = down. */
    float middle(Place p) {
        return (scale == Scale.BACK ? MIDDLE_BACK : MIDDLE)[p.ordinal()];
    }

    float half(Place p) {
        return (scale == Scale.BACK ? HALF_BACK : HALF)[p.ordinal()];
    }

    float lensX(Place p) {
        return x + LENS_X[p.ordinal()] * metre;
    }

    float lensY(Place p) {
        return y - LENS_Y[p.ordinal()] * metre;
    }

    /** A point of the ring. @param share 1 on it, less inside of it */
    float ringX(float degrees, float share) {
        return ringX + ringRx * share * (float) Math.cos(Math.toRadians(degrees));
    }

    float ringY(float degrees, float share) {
        return ringY + ringRy * share * (float) Math.sin(Math.toRadians(degrees));
    }

    /** What a view looks at: its lens and then the points of its arc, x and y in turn. Needs memory. @param share as above */
    float[] view(Place p, float share) {
        return view(p, share, 0);
    }

    /** @param less so many degrees less at both ends */
    float[] view(Place p, float share, float less) {
        int steps = 24;
        float[] c = new float[2 * steps + 4];
        c[0] = lensX(p);
        c[1] = lensY(p);
        for (int i = 0; i <= steps; i++) {
            float at = middle(p) + (half(p) - less) * (2f * i / steps - 1);
            c[2 * i + 2] = ringX(at, share);
            c[2 * i + 3] = ringY(at, share);
        }
        return c;
    }

    static boolean aside(Place p) {
        return p == Place.LEFT || p == Place.RIGHT;
    }
}
