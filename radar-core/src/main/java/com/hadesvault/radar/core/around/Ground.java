/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import com.hadesvault.radar.core.detect.Detection;
import com.hadesvault.radar.core.detect.Track;
import com.hadesvault.radar.core.detect.WideView;

/**
 * From a box in the strip of one camera to a place on the ground. The lower edge of a box says how far away a thing is, its
 * sides say in which direction. A flat shape of the usual size of such a thing is moved until its near edge and its sides are
 * seen at these angles; its middle is the place. The road is taken as flat: with a camera at 0.7 m one degree makes 7.6 to 14 m out of
 * 10 m, so the answer also says how sure it is. One thread only; no memory is taken after the start.
 */
final class Ground {
    /** Points of the table, and the steps between them. The strip is smooth enough for 4 degrees. */
    private static final int COLUMNS = 45, ROWS = 15;
    /** Points of the lower edge; the one that reaches lowest is the nearest. */
    private static final int EDGE = 9;
    /** A box that comes so near to a side of the strip is cut off there. */
    private static final float CUT = 0.03f;
    /** Usual error of a side and of the lower edge in degrees; the second one grows with the angle. */
    static final double SIDE_ERROR = 1.5, LOW_ERROR = 0.6, LOW_GROWS = 0.03;
    /** A box over so many degrees is around something long that stands beside the camera. Its ends say less, and its length is not known. */
    static final double LONG = 110, LONG_ERROR = 20;
    /** Error of what says nothing. */
    static final double NOTHING = 40;
    /** Less below the horizon a lower edge gives no distance, in degrees. */
    static final double LEAST_LOW = 0.8;
    /** Above this sum of squared errors, in usual errors, the shape does not fit. */
    private static final double FITS = 12;
    /**
     * A vehicle whose name says little can be so much wider at each side than its form, in metres; lamps in the dark add to it.
     * That counts as an angle, at most so many degrees.
     */
    static final double SIZE_ERROR = 0.25, SIZE_MOST = 8;
    /** The errors of one look are not independent of each other, and the size is only a usual one. */
    private static final double MORE_ERROR = 1.5;
    private static final double LEAST_X = 0.25 * 0.25, LEAST_Y = 0.35 * 0.35;
    /** Nothing is placed farther away. */
    private static final double FARTHEST = 40;
    private static final int STEPS = 12;

    private final CameraNumbers camera;
    private final WideView view;
    /** The view is shown as in a mirror. */
    private final boolean mirror;
    private final double sin, cos;
    /** Direction and angle below the horizon for the points of the strip. */
    private final float[] turns = new float[COLUMNS * ROWS];
    private final float[] lows = new float[COLUMNS * ROWS];
    private final double[] out = new double[2];
    private final Detection box = new Detection();
    // The shape that is moved, and what is seen of it.
    private double wide, along;
    private double seenLeft, seenRight, seenLow;
    private double errorLeft, errorRight, errorLow;
    private double eLeft, eRight, eLow;
    /** Both ends are seen and the size is not sure: then the direction of its middle and its width count apart. */
    private boolean apart;
    private double errorMiddle, errorHalf, errorNarrow;
    /** Result of {@link #fit}. */
    private double x, y, cost, hxx, hxy, hyy;

    Ground(CameraNumbers camera, WideView view, boolean mirror) {
        this.camera = camera;
        this.view = view;
        this.mirror = mirror;
        sin = Math.sin(Math.toRadians(camera.turn));
        cos = Math.cos(Math.toRadians(camera.turn));
        for (int r = 0, i = 0; r < ROWS; r++) {
            for (int c = 0; c < COLUMNS; c++, i++) {
                view.toPicture((double) c / (COLUMNS - 1), (double) r / (ROWS - 1), out);
                camera.look(mirror ? 1 - out[0] : out[0], out[1], out);
                turns[i] = (float) out[0];
                lows[i] = (float) out[1];
            }
        }
    }

    /** Direction and angle below the horizon of a point of the strip. */
    void look(double column, double row, double[] to) {
        double c = Math.max(0, Math.min(1, column)) * (COLUMNS - 1);
        double r = Math.max(0, Math.min(1, row)) * (ROWS - 1);
        int ci = Math.min(COLUMNS - 2, (int) c);
        int ri = Math.min(ROWS - 2, (int) r);
        c -= ci;
        r -= ri;
        int i = ri * COLUMNS + ci;
        to[0] = between(turns, i, c, r);
        to[1] = between(lows, i, c, r);
    }

    private static double between(float[] t, int i, double c, double r) {
        return (t[i] * (1 - c) + t[i + 1] * c) * (1 - r) + (t[i + COLUMNS] * (1 - c) + t[i + COLUMNS + 1] * c) * r;
    }

    /** Direction and angle of a point of the picture that the mover of the boxes sees. */
    private void lookInPicture(double px, double py, double[] to) {
        camera.look(mirror ? 1 - px : px, py, to);
    }

    /**
     * Seen from this camera that place lies clearly beside the box.
     *
     * @param t    as shares of the picture
     * @param half size of the thing to each side
     * @param most degrees that are no difference
     */
    boolean beside(Track t, double x, double y, double half, double most) {
        double middle = (t.top + t.bottom) / 2;
        lookInPicture(t.left, middle, out);
        double a = out[0];
        lookInPicture(t.right, middle, out);
        double b = out[0];
        double dx = x - camera.x;
        double dy = y - camera.y;
        double turn = Math.toDegrees(Math.atan2(dx * cos - dy * sin, dx * sin + dy * cos));
        most += Math.toDegrees(Math.atan2(half, Math.sqrt(dx * dx + dy * dy)));
        return turn < Math.min(a, b) - most || turn > Math.max(a, b) + most;
    }

    /** @param s has its kind; gets everything else but its box and score */
    void place(Detection d, Spot s) {
        double middle = (d.top + d.bottom) / 2;
        look(d.left, middle, out);
        double a = out[0];
        look(d.right, middle, out);
        double b = out[0];
        s.left = Math.min(a, b);
        s.right = Math.max(a, b);
        s.cutLeft = mirror ? d.right > 1 - CUT : d.left < CUT;
        s.cutRight = mirror ? d.left < CUT : d.right > 1 - CUT;
        s.low = -90;
        for (int i = 0; i < EDGE; i++) {
            look(d.left + (d.right - d.left) * i / (EDGE - 1), d.bottom, out);
            s.low = Math.max(s.low, out[1]);
        }
        s.boxLeft = d.left;
        s.boxTop = d.top;
        s.boxRight = d.right;
        s.boxBottom = d.bottom;
        box.set(0, 0, d.left, d.top, d.right, d.bottom);
        view.toPicture(box);
        s.middleX = (box.left + box.right) / 2;
        s.middleY = (box.top + box.bottom) / 2;
        s.boxWide = box.right - box.left;
        s.boxHigh = box.bottom - box.top;
        view.toPicture((d.left + d.right) / 2, d.bottom, out);
        s.footX = out[0];
        s.footY = out[1];
        s.notCar = d.notCar;
        s.notBig = d.notBig;
        place(s);
    }

    /** The picture of a thing has moved by so much since that look: the angles go with it. @param from may be the same one */
    void moved(Spot from, double dx, double dy, Spot to) {
        lookInPicture(from.footX, from.footY, out);
        double turn = out[0];
        double low = out[1];
        lookInPicture(from.footX + dx, from.footY + dy, out);
        turn = out[0] - turn;
        if (turn > 180) turn -= 360;
        if (turn < -180) turn += 360;
        low = out[1] - low;
        to.copy(from);
        to.left += turn;
        to.right += turn;
        to.low += low;
        place(to, to.form);
    }

    /** From the angles and the kind to a place, with the form that fits best. */
    void place(Spot s) {
        place(s, -1);
    }

    /**
     * Always along the road. Nearly every box that is too wide for that belongs to a longer vehicle, to two of them, or to one
     * that is cut off, so a box alone never says that something stands across.
     *
     * @param only the form that is known already, or -1
     */
    private void place(Spot s, int only) {
        seenLeft = s.left;
        seenRight = s.right;
        seenLow = s.low;
        boolean goesOn = s.right - s.left > LONG;
        double side = goesOn ? LONG_ERROR : SIDE_ERROR;
        // An end that is cut off so far out says as much as the other one: without it a bus beside the car would slide ahead.
        errorLeft = s.cutLeft && !goesOn ? NOTHING : side;
        errorRight = s.cutRight && !goesOn ? NOTHING : side;
        // Too near to the horizon: only its width says how far away it is.
        errorLow = s.low < LEAST_LOW ? NOTHING : LOW_ERROR + LOW_GROWS * s.low;
        apart = Sizes.unsure(s.kind) && !s.cutLeft && !s.cutRight;
        if (apart) {
            double far = camera.height / Math.tan(Math.toRadians(Math.max(LEAST_LOW, s.low)));
            double size = Math.min(SIZE_MOST, Math.toDegrees(Math.atan(SIZE_ERROR / far)));
            errorMiddle = side * Math.sqrt(0.5);
            errorHalf = Math.sqrt(side * side / 2 + size * size);
            // A followed box still has the width of its look, and what drives past gets wider.
            errorNarrow = only < 0 ? errorMiddle : errorHalf;
        }
        int best = -1;
        for (int i = 0; i < Sizes.FORMS; i++) {
            double rare = only < 0 ? Sizes.rare(s.kind, i, s.notCar, s.notBig) : i == only ? 0 : Double.NaN;
            s.cost[i] = Double.NaN;
            if (Double.isNaN(rare)) continue;
            fit(Sizes.wide(s.kind, i), Sizes.along(s.kind, i));
            if (!keep(s)) continue;
            s.cost[i] = cost + rare;
            double[] at = s.at[i];
            at[0] = s.x;
            at[1] = s.y;
            at[2] = s.xx;
            at[3] = s.xy;
            at[4] = s.yy;
            if (best < 0 || s.cost[i] < s.cost[best]) best = i;
        }
        s.fits = best >= 0;
        s.best = s.form = Math.max(0, s.fits ? best : only);
        if (s.fits) s.use(best);
        else rough(s);
    }

    private boolean keep(Spot s) {
        s.x = x;
        s.y = y;
        double all = hxx * hyy - hxy * hxy;
        s.xx = MORE_ERROR * hyy / all + LEAST_X;
        s.yy = MORE_ERROR * hxx / all + LEAST_Y;
        s.xy = -MORE_ERROR * hxy / all;
        double dx = x - camera.x;
        double dy = y - camera.y;
        return cost <= FITS && dx * dx + dy * dy < FARTHEST * FARTHEST;
    }

    /** No shape fits, but something is there: its direction is known, and roughly how far away its foot is. */
    private void rough(Spot s) {
        double turn = Math.toRadians((s.left + s.right) / 2 + camera.turn);
        double far = s.low < LEAST_LOW ? FARTHEST
                : Math.min(FARTHEST, camera.height / Math.tan(Math.toRadians(s.low)) + Sizes.wide(s.kind) / 2);
        double sx = Math.sin(turn);
        double sy = Math.cos(turn);
        s.x = camera.x + far * sx;
        s.y = camera.y + far * sy;
        // Long in the direction of the look, narrow across it.
        double deep = 1 + 0.3 * far;
        double broad = 0.7 + far * Math.toRadians((s.right - s.left) / 4 + SIDE_ERROR);
        deep *= deep;
        broad *= broad;
        s.xx = deep * sx * sx + broad * sy * sy;
        s.yy = deep * sy * sy + broad * sx * sx;
        s.xy = (deep - broad) * sx * sy;
    }

    /** Least squares for two numbers in small steps, from two starts: the near end of the shape, and its middle, at the foot. */
    private void fit(double w, double l) {
        wide = w / 2;
        along = l / 2;
        double turn = Math.toRadians(Math.max(-80, Math.min(80, (seenLeft + seenRight) / 2)) + camera.turn);
        double far = Math.min(FARTHEST, camera.height / Math.tan(Math.toRadians(Math.max(LEAST_LOW, seenLow))) + wide);
        double bx = 0, by = 0, best = Double.MAX_VALUE, bxx = 0, bxy = 0, byy = 0;
        for (int start = 0; start < 2; start++) {
            double from = far + start * along;
            step(camera.x + from * Math.sin(turn), camera.y + from * Math.cos(turn));
            if (cost >= best) continue;
            best = cost;
            bx = x;
            by = y;
            bxx = hxx;
            bxy = hxy;
            byy = hyy;
        }
        cost = best;
        x = bx;
        y = by;
        hxx = bxx;
        hxy = bxy;
        hyy = byy;
    }

    private void step(double px, double py) {
        final double tiny = 1e-3;
        double damp = 0.01;
        double c = miss(px, py);
        for (int i = 0; ; i++) {
            double a = eLeft, b = eRight, d = eLow;
            // Always away from the camera, so that both sides of it give the same answer.
            double out = px < camera.x ? -tiny : tiny;
            miss(px + out, py);
            double ax = (eLeft - a) / out, bx = (eRight - b) / out, dx = (eLow - d) / out;
            miss(px, py + tiny);
            double ay = (eLeft - a) / tiny, by = (eRight - b) / tiny, dy = (eLow - d) / tiny;
            // A little more than nothing, so that there always is an answer.
            hxx = ax * ax + bx * bx + dx * dx + 1e-4;
            hyy = ay * ay + by * by + dy * dy + 1e-4;
            hxy = ax * ay + bx * by + dx * dy;
            x = px;
            y = py;
            cost = c;
            if (i == STEPS) return;
            double gx = ax * a + bx * b + dx * d;
            double gy = ay * a + by * b + dy * d;
            boolean better = false;
            double moved = 0;
            for (int k = 0; k < 6 && !better; k++) {
                double mxx = hxx + damp;
                double myy = hyy + damp;
                double all = mxx * myy - hxy * hxy;
                double sx = (hxy * gy - myy * gx) / all;
                double sy = (hxy * gx - mxx * gy) / all;
                moved = Math.sqrt(sx * sx + sy * sy);
                if (moved > 3) {
                    sx *= 3 / moved;
                    sy *= 3 / moved;
                }
                double n = miss(px + sx, py + sy);
                better = n < c;
                if (better) {
                    px += sx;
                    py += sy;
                    c = n;
                    damp *= 0.3;
                } else {
                    damp *= 6;
                }
            }
            if (!better || moved < 0.005) return;
            miss(px, py);
        }
    }

    /** Sum of the squared differences between what is seen and what would be seen of the shape there. */
    private double miss(double px, double py) {
        double dx = px - camera.x;
        double dy = py - camera.y;
        double left = 360, right = -360;
        for (int i = 0; i < 4; i++) {
            double cx = dx + (i < 2 ? -wide : wide);
            double cy = dy + (i % 2 == 0 ? -along : along);
            double turn = Math.toDegrees(Math.atan2(cx * cos - cy * sin, cx * sin + cy * cos));
            left = Math.min(left, turn);
            right = Math.max(right, turn);
        }
        double nx = Math.max(0, Math.abs(dx) - wide);
        double ny = Math.max(0, Math.abs(dy) - along);
        double near = Math.max(0.15, Math.sqrt(nx * nx + ny * ny));
        if (apart) {
            eLeft = (left + right - seenLeft - seenRight) / 2 / errorMiddle;
            double less = (right - left - seenRight + seenLeft) / 2;
            // Lamps make a box wider, but nothing makes a vehicle as narrow as a pole.
            eRight = less / (less > 0 ? errorNarrow : errorHalf);
        } else {
            eLeft = (left - seenLeft) / errorLeft;
            eRight = (right - seenRight) / errorRight;
        }
        eLow = (Math.toDegrees(Math.atan2(camera.height, near)) - seenLow) / errorLow;
        return eLeft * eLeft + eRight * eRight + eLow * eLow;
    }
}
