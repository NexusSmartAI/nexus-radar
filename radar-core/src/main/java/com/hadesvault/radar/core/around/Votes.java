/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

/**
 * Where a thing stands while the own car stands too. Two cameras put the same still thing at places that differ by a metre and
 * more, always by the same: no noise that goes away, and no movement. So each camera has one vote, the mean of its looks, and
 * the place is what the votes say together. No memory is taken after the start.
 */
final class Votes {
    /** A new look counts at least so much in the mean of its camera. */
    private static final double GAIN = 0.2;
    /** With less of its box where this camera first saw it, the thing stands elsewhere now, or that first look was a bad one. */
    private static final double SAME_BOX = 0.45;
    /** One camera agrees with itself to about 0.2 m. Twice so much nearer, in metres and for each metre of distance: it comes. */
    private static final double NEARER = 0.4, NEARER_GROWS = 0.04;

    private final int[] looks;
    private final int[] nearer;
    /** How far away the last look put it. */
    private final double[] last;
    /** For each camera the mean place with its covariance, and the box of its first look. */
    private final double[][] mean;
    private final double[][] box;
    /** What they say together. */
    double x, y, xx, xy, yy;

    Votes(int cameras) {
        looks = new int[cameras];
        nearer = new int[cameras];
        last = new double[cameras];
        mean = new double[cameras][5];
        box = new double[cameras][4];
    }

    void clear() {
        for (int i = 0; i < looks.length; i++) looks[i] = nearer[i] = 0;
    }

    void add(Spot s, int v) {
        if (looks[v] > 0 && same(box[v], s.middleX, s.middleY, s.boxWide, s.boxHigh) < SAME_BOX) {
            // What comes nearer goes on to do so, also when its box has grown out of the old one.
            for (int i = 0; i < looks.length; i++) looks[i] = 0;
        }
        double[] m = mean[v];
        double g = Math.max(GAIN, 1.0 / ++looks[v]);
        m[0] += g * (s.x - m[0]);
        m[1] += g * (s.y - m[1]);
        m[2] += g * (s.xx - m[2]);
        m[3] += g * (s.xy - m[3]);
        m[4] += g * (s.yy - m[4]);
        if (looks[v] > 1) return;
        box[v][0] = s.middleX;
        box[v][1] = s.middleY;
        box[v][2] = s.boxWide;
        box[v][3] = s.boxHigh;
    }

    /**
     * Before {@link #add}: this is the second look in a row that puts it clearly nearer; for a person or a two-wheeler the first
     * one is enough, because in the dark nothing else shows it until the next look. Far away, or when it rolls slowly, no
     * picture shows that it moves, and a mean would stay behind, on the side where it looks harmless.
     */
    boolean comes(Spot s, int v) {
        if (looks[v] == 0) return false;
        double far = Math.sqrt(s.x * s.x + s.y * s.y);
        double was = Math.sqrt(mean[v][0] * mean[v][0] + mean[v][1] * mean[v][1]);
        boolean on = nearer[v] == 0 || far < last[v];
        last[v] = far;
        nearer[v] = !on || was - far <= NEARER + NEARER_GROWS * far ? 0 : nearer[v] + 1;
        return nearer[v] > (s.kind.vulnerable ? 0 : 1);
    }

    /** Overlap of two boxes, each given by its middle and its sides. */
    private static double same(double[] a, double x, double y, double wide, double high) {
        double w = Math.min(a[0] + a[2] / 2, x + wide / 2) - Math.max(a[0] - a[2] / 2, x - wide / 2);
        double h = Math.min(a[1] + a[3] / 2, y + high / 2) - Math.max(a[1] - a[3] / 2, y - high / 2);
        return w <= 0 || h <= 0 ? 0 : w * h / (a[2] * a[3] + wide * high - w * h);
    }

    /** Those of another record are about the same place: no camera saw the two in different boxes. */
    boolean same(Votes o) {
        for (int i = 0; i < looks.length; i++) {
            double[] b = box[i];
            if (looks[i] > 0 && o.looks[i] > 0 && same(o.box[i], b[0], b[1], b[2], b[3]) < SAME_BOX) return false;
        }
        return true;
    }

    /** The votes of another record of the same thing: for each camera those that rest on more looks. */
    void take(Votes o) {
        for (int i = 0; i < looks.length; i++) {
            if (o.looks[i] <= looks[i]) continue;
            looks[i] = o.looks[i];
            nearer[i] = o.nearer[i];
            last[i] = o.last[i];
            System.arraycopy(o.mean[i], 0, mean[i], 0, mean[i].length);
            System.arraycopy(o.box[i], 0, box[i], 0, box[i].length);
        }
    }

    /** Counts them together, each by how sure it is. @return false when there are none */
    boolean count() {
        int cameras = 0;
        double a = 0, b = 0, d = 0, e = 0, f = 0;
        for (int i = 0; i < looks.length; i++) {
            if (looks[i] == 0) continue;
            cameras++;
            double[] m = mean[i];
            double all = m[2] * m[4] - m[3] * m[3];
            double ia = m[4] / all;
            double ib = -m[3] / all;
            double id = m[2] / all;
            a += ia;
            b += ib;
            d += id;
            e += ia * m[0] + ib * m[1];
            f += ib * m[0] + id * m[1];
        }
        if (cameras == 0) return false;
        double all = a * d - b * b;
        x = (d * e - b * f) / all;
        y = (a * f - b * e) / all;
        // Not surer than one camera is, because they do not agree so well.
        xx = cameras * d / all;
        xy = -cameras * b / all;
        yy = cameras * a / all;
        return true;
    }
}
