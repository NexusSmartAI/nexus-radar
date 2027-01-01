/*
 * Copyright 2027 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

/**
 * How a thing is drawn: its sides, and its middle against the place of its record. What a look or a join changes at once, the
 * figure does over a moment, so that it never jumps. Only for the eyes: gaps, lanes and alerts use the record.
 */
final class Outline {
    /** Metres in a second that the middle moves because of that, and twice as much for the length, so that one end rests. */
    static final double SLIDES = 2.5;
    /** But it is there after so many milliseconds: a figure that is late shows a thing where it is not. */
    static final double LONGEST_MS = 1500;

    // What it will be, and what it still is away from that at a moment, fading out over so many milliseconds.
    double toWide, toAlong, toX, toY;
    private double offWide, offAlong, offX, offY;
    private long fromMs;
    private double lasts;
    /** At the moment that was asked for last. */
    double wide, along, x, y;

    void begin(double wide, double along) {
        toWide = wide;
        toAlong = along;
        toX = toY = offWide = offAlong = offX = offY = 0;
        lasts = 0;
    }

    /** Nobody has seen it yet, so it is there at once. */
    void settle() {
        offWide = offAlong = offX = offY = 0;
        lasts = 0;
    }

    void at(long ms) {
        double left = lasts <= 0 ? 0 : Math.max(0, Math.min(1, 1 - (ms - fromMs) / lasts));
        wide = toWide + offWide * left;
        along = toAlong + offAlong * left;
        x = toX + offX * left;
        y = toY + offY * left;
    }

    /** From now on it has this size, and its middle so far from the place of the record. */
    void to(double newWide, double newAlong, double newX, double newY, long ms) {
        if (Math.abs(newWide - toWide) + Math.abs(newAlong - toAlong) + Math.abs(newX - toX) + Math.abs(newY - toY) < 0.01) return;
        at(ms);
        toWide = newWide;
        toAlong = newAlong;
        toX = newX;
        toY = newY;
        fade(ms);
    }

    /** The record has another place at once, so much farther to the right and ahead. */
    void moved(double dx, double dy, long ms) {
        if (dx == 0 && dy == 0) return;
        at(ms);
        x -= dx;
        y -= dy;
        fade(ms);
    }

    /** It goes on with the figure of another record, whose place is so much farther to the right and ahead. */
    void from(Outline o, double dx, double dy, long ms) {
        o.at(ms);
        at(ms);
        wide = o.wide;
        along = o.along;
        x = o.x + dx;
        y = o.y + dy;
        fade(ms);
    }

    private void fade(long ms) {
        offWide = wide - toWide;
        offAlong = along - toAlong;
        offX = x - toX;
        offY = y - toY;
        fromMs = ms;
        double way = Math.max(Math.sqrt(offX * offX + offY * offY), Math.max(Math.abs(offAlong), Math.abs(offWide)) / 2);
        lasts = Math.min(LONGEST_MS, 1000 / SLIDES * way);
    }
}
