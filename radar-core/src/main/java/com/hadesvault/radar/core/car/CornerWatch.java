/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.car;

import java.util.ArrayDeque;

/**
 * Finds out from GPS that the car has really turned a corner: its course changes by {@link #CORNER} or more while it moves for
 * {@link #WINDOW_MS} at most. A long bend of the road is slower than that. Standing at a crossing does not count as time.
 * Courses are used at once and never kept.
 */
final class CornerWatch {
    static final float CORNER = 50;
    static final long WINDOW_MS = 12_000;
    /** Without news for so long nobody knows what the car did meanwhile. */
    private static final long GAP_MS = 3500;
    private static final float STANDING_KMH = 3;
    /** Slower than this the course of GPS is not reliable, and faster than the other one nobody turns a corner. */
    private static final float LEAST_KMH = 8;
    private static final float MOST_KMH = 70;
    /** No car turns so much between two answers, so it was a fault or it went backwards. */
    private static final float JUMP = 120;

    private static final class Point {
        final long moved;
        final float angle;

        Point(long moved, float angle) {
            this.moved = moved;
            this.angle = angle;
        }
    }

    private final ArrayDeque<Point> points = new ArrayDeque<>();
    private long heardAt;
    /** Time in which the car moved. */
    private long moved;
    private float bearing;
    /** Goes on over 360. */
    private float angle;

    void clear() {
        points.clear();
    }

    /** What was before does not count any more, only the course of the car now. */
    void fresh() {
        Point last = points.peekLast();
        points.clear();
        if (last != null) points.add(last);
    }

    /**
     * @param bearing in degrees clockwise from north, NaN when not known
     * @param kmh     NaN when not known
     * @return above 0 after a corner to the right, below 0 after one to the left, else 0
     */
    int course(float bearing, float kmh, long now) {
        if (Float.isNaN(kmh)) return 0;
        long passed = now - heardAt;
        heardAt = now;
        if (passed < 0 || passed > GAP_MS) points.clear();
        if (kmh < STANDING_KMH) return 0;
        if (!points.isEmpty()) moved += passed;
        if (Float.isNaN(bearing) || kmh < LEAST_KMH || kmh > MOST_KMH) return 0;
        float step = points.isEmpty() ? 0 : between(this.bearing, bearing);
        this.bearing = bearing;
        if (Math.abs(step) > JUMP) points.clear();
        angle = points.isEmpty() ? 0 : angle + step;
        while (!points.isEmpty() && moved - points.peekFirst().moved > WINDOW_MS) points.removeFirst();
        float most = 0;
        for (Point p : points) {
            if (Math.abs(angle - p.angle) > Math.abs(most)) most = angle - p.angle;
        }
        points.add(new Point(moved, angle));
        return Math.abs(most) < CORNER ? 0 : most > 0 ? 1 : -1;
    }

    /** From one course to another, -180 to 180, above 0 to the right. */
    static float between(float from, float to) {
        float d = (to - from) % 360;
        return d > 180 ? d - 360 : d < -180 ? d + 360 : d;
    }
}
