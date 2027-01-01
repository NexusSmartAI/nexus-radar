/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.core.source.Place;

/**
 * Where everything stands on a surface of one size: the view of the road, and the place for the words. A wide surface has them in a
 * column at its right side, beside the road; a small or upright one in a band below it. No Android classes.
 */
final class Stage {
    /** What is seen of the road, in metres ahead of the own car and behind it; on a little surface less, so that all is bigger. */
    enum Scale {
        DRIVE(14.3f, -10.5f, 11, -8.6f),
        /** Reversing: most of the room is behind the car. */
        BACK(6.5f, -13, 5.2f, -10.6f);

        final float ahead, behind, aheadLittle, behindLittle;

        Scale(float ahead, float behind, float aheadLittle, float behindLittle) {
            this.ahead = ahead;
            this.behind = behind;
            this.aheadLittle = aheadLittle;
            this.behindLittle = behindLittle;
        }
    }

    /** Which one is shown. It changes seldom: the driver has to find everything again each time. */
    static final class Choice {
        /** So fast nobody is still parking, and the road ahead is needed. */
        private static final float LEAVES_KMH = 12;
        private static final long HOLD_MS = 5000;
        private Scale now;
        private long sinceMs;
        /** When the other one can come without anything new, else never. */
        long dueMs = Long.MAX_VALUE;

        /** Within one step no speed changes the view. */
        static int step(float kmh) {
            return kmh >= LEAVES_KMH ? 1 : 0;
        }

        /** @param kmh NaN when not known */
        Scale of(boolean back, float kmh, long ms) {
            Scale to = back ? Scale.BACK : Scale.DRIVE;
            // Whoever drives backwards cannot wait. While parking the gear changes again and again.
            boolean waits = now == Scale.BACK && !back && !(kmh >= LEAVES_KMH) && ms - sinceMs < HOLD_MS;
            dueMs = waits ? sinceMs + HOLD_MS : Long.MAX_VALUE;
            if (waits) return now;
            if (back || to != now) sinceMs = ms;
            now = to;
            return to;
        }
    }

    /** The own car, half of it in metres, with its mirrors. */
    static final float CAR_LONG = 2.2f, CAR_WIDE = 1.02f;
    /** Half the width of a lane, and the edge of the drawn road, in metres from the own middle. */
    static final float LANE = 1.75f, EDGE = 5.4f;
    /** The view on the home screen of the launcher, for which the drawing was made. */
    private static final float HOME_W = 720, HOME_H = 488;
    /** The card for which the band was made. */
    private static final float CARD_W = 520, CARD_H = 392;
    private static final float FULL_FROM_W = 800, FULL_FROM_H = 480;
    /** In a smaller column the words would have to be cut. */
    private static final float COLUMN_FROM = 0.7f;
    /** Below this height there is one line of words at most. */
    private static final float LOW = 260;
    /** Width of the column, and from it to the edge of the surface. */
    private static final float COLUMN = 232, EDGE_ROOM = 16;

    final int width;
    final int height;
    final Scale scale;
    final Eye eye;
    /** Pixels for one metre at the own car. */
    final float metre;
    /** How much bigger or smaller than on the home screen all lines, signs and words are. */
    final float size;
    /** The words stand in a column beside the road. Then this is its place, and the band has no height. */
    final boolean column;
    final float columnX, columnWide;
    /** The band for words reaches from here to the lower edge; the same as the height without one. */
    final float bottom;
    /** Sizes of texts. */
    final float text;
    final float least;
    /** So big that there is room for the explanation of the signs. */
    final boolean full;
    /** So small that a side which is not watched has room for its words only. */
    final boolean little;
    /** Half the size of a round sign, in pixels. */
    final float sign;
    /** No near end of a thing is farther ahead or behind than this, or too little of it would be seen. In metres. */
    final float most, leastY;
    /** The ground that the road covers, a little more than is seen. */
    final float from, to;
    /** How far from the end of the car, and from its middle to the side, something is drawn that is so many metres away. In metres. */
    final Press ahead, behind, aside;

    /** @param leastText in pixels; no text is smaller. @param words whether the words stand here too */
    Stage(int width, int height, float leastText, boolean words, Scale scale) {
        this.width = width;
        this.height = height;
        this.scale = scale;
        least = leastText;
        float home = Math.min(width / HOME_W, height / HOME_H);
        column = words && home >= COLUMN_FROM && home >= COLUMN_FROM * leastText / 18;
        size = column ? home : Math.min(width / 400f, height / HOME_H);
        full = column && width >= FULL_FROM_W && height >= FULL_FROM_H;
        little = size < 0.6f;
        float card = Math.min(width / CARD_W, height / CARD_H);
        float band = !words || column ? 0 : height < LOW ? leastText * 1.5f : Math.max(52 * card, leastText * 2.7f);
        bottom = height - Math.min(band, height * 0.4f);
        columnWide = COLUMN * size;
        columnX = width - (EDGE_ROOM + COLUMN) * size;
        float middle = column ? Math.min(0.4f * width, width - 458 * size) : width / 2f;
        eye = new Eye(middle, 3 * size, bottom - 3 * size, little ? scale.aheadLittle : scale.ahead, little ? scale.behindLittle : scale.behind,
                width / 2f / (EDGE + 0.5f));
        metre = eye.metre(0);
        text = Math.max(leastText, 24 * card);
        sign = Math.max(19.5f * size, 0.62f * leastText);
        most = eye.ground(36 * size);
        leastY = Math.min(-CAR_LONG - 1, eye.ground(bottom - 74 * size));
        from = eye.ground(height) - 3;
        to = eye.ground(0) + 5;
        ahead = new Press(most - CAR_LONG, 20);
        behind = new Press(-leastY - CAR_LONG, 20);
        aside = new Press(Math.min(6.3f, (width / 2f - sign) / metre), 14);
    }

    /** The place of something on the ground that is so many metres ahead stays between these, in metres aside. */
    float left(float y) {
        return -eye.x / eye.metre(y);
    }

    float right(float y) {
        return ((column ? columnX - 8 * size : width) - eye.x) / eye.metre(y);
    }

    static boolean aside(Place p) {
        return p == Place.LEFT || p == Place.RIGHT;
    }
}
