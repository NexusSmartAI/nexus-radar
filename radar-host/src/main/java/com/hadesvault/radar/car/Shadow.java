/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.core.source.Place;

/**
 * What a big vehicle hides from the camera that looks at it: from its near edge to the ring. It uses the drawn place, so it does
 * not shake more than the figure. No Android classes, and no new memory.
 */
final class Shadow {
    /** At once. */
    static final int MOST = 4;
    /** Points at the ring. */
    private static final int FAR = 5;

    /** Two at the near edge, the others at the ring; x and y in turn. */
    final float[] corners = new float[2 * (FAR + 2)];

    /** @return false when there is none, because nobody looks there */
    boolean of(Things.Thing t, Stage s, CarState state) {
        float dy = t.y - s.y;
        Place side = Math.abs(dy) < Stage.CAR_LONG * s.metre + t.down ? t.x < s.x ? Place.LEFT : Place.RIGHT : dy < 0 ? Place.FRONT : Place.REAR;
        if (!state.side(side).watch.watched()) return false;
        float lx = s.lensX(side);
        float ly = s.lensY(side);
        // A little inside of the figure, so that no light shows between both.
        float w = t.halfW * 0.9f;
        float h = t.down * 0.96f;
        double middle = Math.atan2(t.y - ly, t.x - lx);
        double from = Double.MAX_VALUE, to = -Double.MAX_VALUE;
        float ax = 0, ay = 0, bx = 0, by = 0;
        for (int i = 0; i < 4; i++) {
            float x = t.x + (i % 2 == 0 ? -w : w) - lx;
            float y = t.y + (i < 2 ? -h : h) - ly;
            double at = turn(Math.atan2(y, x) - middle);
            if (at < from) {
                from = at;
                ax = x;
                ay = y;
            }
            if (at > to) {
                to = at;
                bx = x;
                by = y;
            }
        }
        // Inside of the light of this view, so nothing has to be cut off.
        float m = s.middle(side);
        double low = Math.max(from, edge(s, m - s.half(side), lx, ly, middle));
        double high = Math.min(to, edge(s, m + s.half(side), lx, ly, middle));
        if (low >= high) return false;
        near(0, low + middle, lx, ly, ax, ay, bx, by);
        for (int i = 0; i < FAR; i++) if (!far(2 + 2 * i, low + (high - low) * i / (FAR - 1) + middle, lx, ly, s)) return false;
        near(2 * FAR + 2, high + middle, lx, ly, ax, ay, bx, by);
        return true;
    }

    private static double turn(double v) {
        return Math.atan2(Math.sin(v), Math.cos(v));
    }

    private static double edge(Stage s, float degrees, float lx, float ly, double middle) {
        return turn(Math.atan2(s.ringY(degrees, 1) - ly, s.ringX(degrees, 1) - lx) - middle);
    }

    /** Where the ray meets the line between the two outer corners of the vehicle. */
    private void near(int at, double angle, float lx, float ly, float ax, float ay, float bx, float by) {
        double c = Math.cos(angle);
        double r = Math.sin(angle);
        double k = (ax * (by - ay) - ay * (bx - ax)) / (c * (by - ay) - r * (bx - ax));
        corners[at] = lx + (float) (c * k);
        corners[at + 1] = ly + (float) (r * k);
    }

    /** Where it meets the inner edge of the ring. */
    private boolean far(int at, double angle, float lx, float ly, Stage s) {
        double rx = s.ringRx - s.ringWidth;
        double ry = s.ringRy - s.ringWidth;
        double c = Math.cos(angle) / rx;
        double r = Math.sin(angle) / ry;
        double x = (lx - s.ringX) / rx;
        double y = (ly - s.ringY) / ry;
        double a = c * c + r * r;
        double b = x * c + y * r;
        double root = b * b - a * (x * x + y * y - 1);
        if (root <= 0) return false;
        double k = (-b + Math.sqrt(root)) / a;
        // The vehicle stands on the ring already.
        if (at == 2 && k < Math.hypot(corners[0] - lx, corners[1] - ly)) return false;
        corners[at] = lx + (float) (c * rx * k);
        corners[at + 1] = ly + (float) (r * ry * k);
        return true;
    }
}
