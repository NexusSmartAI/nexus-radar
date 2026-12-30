/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import com.hadesvault.radar.core.source.Place;

import java.util.Locale;

/**
 * A lens in few words, for cameras that nobody has measured: how far it sees to the side, and how far it looks down. Three
 * ready choices are enough for the network, because it only needs upright things to stand upright. They are too rough for
 * metres: with them Radar may say "near", but no distance. Does not change.
 */
public final class LensShape {
    public enum Kind {
        /** Straight things look straight in its picture, so nothing has to be done. */
        NORMAL,
        /** A camera behind the windscreen: about 130 degrees from side to side. */
        WIDE,
        /** A camera of a 360 system: more than 180 degrees, with a round picture. */
        FISHEYE
    }

    /** The usual mounting of such a camera is meant. */
    static final int USUAL = -1;
    private static final int WIDE_HALF = 65, FISHEYE_HALF = 100;
    private static final int LEAST_HALF = 45, MOST_HALF = 115, MOST_DOWN = 80;

    public static final LensShape NORMAL = new LensShape(Kind.NORMAL, 0, USUAL);
    public static final LensShape WIDE = new LensShape(Kind.WIDE, WIDE_HALF, USUAL);
    public static final LensShape FISHEYE = new LensShape(Kind.FISHEYE, FISHEYE_HALF, USUAL);

    public final Kind kind;
    /** Degrees from the middle to the left or right edge of the picture. */
    final int half;
    private final int down;

    private LensShape(Kind kind, int half, int down) {
        this.kind = kind;
        this.half = half;
        this.down = down;
    }

    /** The same lens a little wider or narrower, or looking further down, as the user has set it on the screen. */
    public LensShape with(int half, int down) {
        if (kind == Kind.NORMAL) return this;
        return new LensShape(kind, Math.max(LEAST_HALF, Math.min(MOST_HALF, half)), Math.max(0, Math.min(MOST_DOWN, down)));
    }

    public int half() {
        return half;
    }

    /** Degrees below the horizon at which the middle of the picture looks. */
    public int down(Place place) {
        if (down != USUAL) return down;
        // Estimated for cameras in a windscreen; the others are those of the first car.
        if (kind == Kind.WIDE) return place == Place.FRONT ? 5 : place == Place.REAR ? 15 : 25;
        return place == Place.FRONT ? 24 : place == Place.REAR ? 48 : 42;
    }

    /** Metres above the road, estimated. */
    double height(Place place) {
        if (kind == Kind.WIDE) return place == Place.FRONT ? 1.3 : 1.1;
        return place == Place.FRONT ? 0.7 : place == Place.REAR ? 1.2 : 1.1;
    }

    /** The opposite of {@link #toString}. @return NORMAL for anything that is not known: then the picture stays as it is */
    public static LensShape read(String text) {
        if (text == null) return NORMAL;
        String[] part = text.split(",");
        for (LensShape l : new LensShape[]{NORMAL, WIDE, FISHEYE}) {
            if (!l.kind.name().toLowerCase(Locale.ROOT).equals(part[0])) continue;
            if (part.length != 3) return l;
            try {
                int down = Integer.parseInt(part[2]);
                LensShape s = l.with(Integer.parseInt(part[1]), Math.max(0, down));
                return down == USUAL ? new LensShape(s.kind, s.half, USUAL) : s;
            } catch (NumberFormatException e) {
                return l;
            }
        }
        return NORMAL;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof LensShape && ((LensShape) o).toString().equals(toString());
    }

    @Override
    public int hashCode() {
        return toString().hashCode();
    }

    @Override
    public String toString() {
        String name = kind.name().toLowerCase(Locale.ROOT);
        return kind == Kind.NORMAL ? name : name + "," + half + "," + down;
    }
}
