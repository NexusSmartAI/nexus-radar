/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.road;

import com.hadesvault.radar.core.source.Place;

/**
 * The lines of the own lane in one picture, as far as they were surely seen. No line never means that there is none. Every
 * thread that reads them has an object of its own, see {@link RoadWatch#copyTo}, so nothing new is made for a picture.
 */
public final class RoadMarks {
    /** Points of one line. */
    public static final int POINTS = 10;
    /** A line is not drawn on a picture that is so much newer or older. */
    public static final long SHOW_MS = 500;

    /** One line in the picture of the camera, which bends it. */
    public static final class Mark {
        /** Surely seen; else the rest means nothing. */
        public boolean seen;
        /** x and y of each point as shares of the picture, the nearest first. */
        final float[] points = new float[2 * POINTS];
        /** Time of the last picture that showed it. */
        long seenMs;

        public float x(int i) {
            return points[2 * i];
        }

        public float y(int i) {
            return points[2 * i + 1];
        }

        /** @param pictureMs when the drawn picture was taken */
        public boolean fits(long pictureMs) {
            return seen && Math.abs(pictureMs - seenMs) <= SHOW_MS;
        }

        private void copy(Mark from) {
            seen = from.seen;
            seenMs = from.seenMs;
            System.arraycopy(from.points, 0, points, 0, points.length);
        }
    }

    public final Mark left = new Mark(), right = new Mark();
    /** When the look was, in the time of the engine. */
    public long lookMs;
    /** The side on which the car has left its lane last, null: never. The number is another one for each time. */
    public Place crossed;
    public int number;
    public long crossedMs;

    public boolean any() {
        return left.seen || right.seen;
    }

    void copy(RoadMarks from) {
        left.copy(from.left);
        right.copy(from.right);
        lookMs = from.lookMs;
        crossed = from.crossed;
        number = from.number;
        crossedMs = from.crossedMs;
    }
}
