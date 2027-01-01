/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.LabelMap;
import com.hadesvault.radar.core.detect.PostProcess;
import com.hadesvault.radar.core.detect.WideView;
import com.hadesvault.radar.core.source.Place;

/** A flat road with things on it, and the boxes in which the four cameras of the first car would see them. */
final class Street {
    static final Place[] PLACES = {Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT};
    static final CarCameras CAR = CarCameras.first();
    private static final Ground[] GROUNDS = new Ground[4];
    private static final WideView[] VIEWS = new WideView[4];

    static {
        for (int i = 0; i < 4; i++) {
            VIEWS[i] = WideView.of(PLACES[i]);
            GROUNDS[i] = new Ground(CAR.of(PLACES[i]), VIEWS[i], i == 1);
        }
    }

    private final Detection[] raw = Detection.array(PostProcess.MAX);
    private int count;
    final PostProcess post = new PostProcess();

    static Around around() {
        Around a = new Around(CAR, Traffic.LEFT_HAND);
        for (int i = 0; i < 4; i++) a.view(PLACES[i], VIEWS[i], i == 1);
        return a;
    }

    static Ground ground(Place p) {
        return GROUNDS[index(p)];
    }

    static WideView view(Place p) {
        return VIEWS[index(p)];
    }

    private static int index(Place p) {
        for (int i = 0; i < 4; i++) if (PLACES[i] == p) return i;
        throw new IllegalArgumentException();
    }

    /** The box of a thing of the usual size and 1.5 m height, or null when the camera does not see it. */
    static float[] box(Place p, Kind k, double x, double y) {
        CameraNumbers c = CAR.of(p);
        double w = Sizes.wide(k) / 2, l = Sizes.along(k) / 2;
        double turn = Math.toRadians(c.turn);
        double left = 360, right = -360;
        for (int i = 0; i < 4; i++) {
            double dx = x - c.x + (i < 2 ? -w : w);
            double dy = y - c.y + (i % 2 == 0 ? -l : l);
            double a = Math.toDegrees(Math.atan2(dx * Math.cos(turn) - dy * Math.sin(turn), dx * Math.sin(turn) + dy * Math.cos(turn)));
            left = Math.min(left, a);
            right = Math.max(right, a);
        }
        if (right > 86 || left < -86) return null;
        double near = Math.hypot(Math.max(0, Math.abs(x - c.x) - w), Math.max(0, Math.abs(y - c.y) - l));
        double low = Math.toDegrees(Math.atan2(c.height, near));
        Ground g = ground(p);
        boolean mirror = p == Place.REAR;
        double a = column(g, mirror ? right : left, mirror);
        double b = column(g, mirror ? left : right, mirror);
        double from = 0.1, to = 1;
        for (int i = 0; i < 40; i++) {
            double m = (from + to) / 2;
            if (lowest(g, a, b, m) < low) from = m;
            else to = m;
        }
        return new float[]{(float) a, (float) Math.max(0, from - 0.3), (float) b, (float) from};
    }

    /** The box of something of that size, cut off where the picture ends, or null when the camera does not see it. */
    static float[] part(Place p, double wide, double along, double high, double x, double y) {
        CameraNumbers c = CAR.of(p);
        double turn = Math.toRadians(c.turn);
        Ground g = ground(p);
        double[] edge = new double[2];
        g.look(0, 0.5, edge);
        double one = edge[0];
        g.look(1, 0.5, edge);
        double from = Math.min(one, edge[0]), to = Math.max(one, edge[0]);
        double left = 360, right = -360, near = 1e9;
        // Points all around it; those beside the picture are not seen.
        for (int i = 0; i < 400; i++) {
            double k = i % 100 / 50.0 - 1;
            double dx = x - c.x + wide / 2 * (i < 100 ? -1 : i < 200 ? 1 : k);
            double dy = y - c.y + along / 2 * (i < 200 ? k : i < 300 ? -1 : 1);
            double a = Math.toDegrees(Math.atan2(dx * Math.cos(turn) - dy * Math.sin(turn), dx * Math.sin(turn) + dy * Math.cos(turn)));
            if (a < from || a > to) continue;
            left = Math.min(left, a);
            right = Math.max(right, a);
            near = Math.min(near, Math.hypot(dx, dy));
        }
        if (left > right) return null;
        boolean mirror = p == Place.REAR;
        double a = column(g, mirror ? right : left, mirror);
        double b = column(g, mirror ? left : right, mirror);
        return new float[]{(float) a, (float) row(g, a, b, Math.toDegrees(Math.atan2(c.height - high, near))), (float) b,
                (float) row(g, a, b, Math.toDegrees(Math.atan2(c.height, near)))};
    }

    private static double row(Ground g, double a, double b, double low) {
        double from = 0, to = 1;
        for (int i = 0; i < 40; i++) {
            double m = (from + to) / 2;
            if (lowest(g, a, b, m) < low) from = m;
            else to = m;
        }
        return from;
    }

    private static double column(Ground g, double turn, boolean mirror) {
        double from = 0, to = 1;
        double[] out = new double[2];
        for (int i = 0; i < 40; i++) {
            double m = (from + to) / 2;
            g.look(m, 0.5, out);
            if (out[0] < turn != mirror) from = m;
            else to = m;
        }
        return from;
    }

    private static double lowest(Ground g, double a, double b, double row) {
        double[] out = new double[2];
        double most = -90;
        for (int i = 0; i < 9; i++) {
            g.look(a + (b - a) * i / 8, row, out);
            most = Math.max(most, out[1]);
        }
        return most;
    }

    Street empty() {
        count = 0;
        return this;
    }

    /** @return this, also when the camera cannot see it */
    Street with(Place p, Kind k, double x, double y, float score) {
        float[] b = box(p, k, x, y);
        return b == null ? this : with(k, score, b);
    }

    Street with(Kind k, float score, float... b) {
        Detection d = raw[count++];
        d.set(0, score, b[0], b[1], b[2], b[3]);
        d.kind = k;
        return this;
    }

    /** One look with everything that was put there. */
    PostProcess look() {
        // A model that knows the roads needs no proof of size.
        post.run(raw, count, LABELS, 0.2f, null, 1);
        return post;
    }

    private static final LabelMap LABELS = LabelMap.parse("person\ncar\nthree wheeler\n");
}
