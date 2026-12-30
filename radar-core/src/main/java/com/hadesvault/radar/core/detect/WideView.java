/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

import com.hadesvault.radar.core.source.Place;

/**
 * Makes a straight, wide strip out of the very wide picture of a 360 camera. The network knows upright people and cars; near
 * the edges of such a picture they lean and are bent, and a third of it is black border, sky or the own car. In the strip
 * upright things are upright, each part has the same scale, and the same number of points shows more of what matters.
 *
 * <p>Measured with recordings of the first car: a lens where the distance from the middle grows evenly with the angle, and
 * how far each camera looks down. Another set of cameras can differ. One thread only.
 */
public final class WideView {
    /** Size of the picture that it reads, and of the strip. The strip has the size of the network's input. */
    public static final int FROM_W = 480, FROM_H = 270;
    public static final int W = 480, H = 160;

    /** To the left and right, in degrees. */
    private static final double SIDE = 88;
    /** Points of the read picture for 90 degrees away from the middle. */
    private static final double QUARTER = 215;
    /** Parts of a side that are used to find the box in the picture again; the corners would make it too big. */
    private static final float CORNER = 0.2f;
    private static final int STEPS = 7;

    /** Nearer to the horizon a wrong degree means many metres. Degrees below it. */
    private static final double MEASURE_FROM = 6;
    /** A box that begins so few degrees below the upper edge is cut off there. */
    private static final double CUT = 1;
    /** Metres before and behind the car, and beside it, where only the doors matter. The strips begin at 1.0, 1.3 and 1.5. */
    private static final double NEAR_M = 2.5, BESIDE_M = 1.8;
    /** Half of the width of the car with some room for its mirrors, in metres. */
    private static final double HALF_CAR = 1.1;

    private final double lens;
    private final boolean side;
    /** The left camera sees the own front at its right edge, the right camera at its left edge. */
    private final boolean carAtRight;
    private final double down;
    private final double from;
    private final double to;
    /** For each point of the strip the upper left of four points of the picture, or -1 outside of it. */
    private final int[] at = new int[W * H];
    /** Weight of the right points in the upper four bits, of the lower points in the others. */
    private final byte[] weight = new byte[W * H];
    private double x;
    private double y;
    /** Results of {@link #measure}, in metres. */
    float tall;
    float wide;
    /** Neither too far away to measure nor cut off by the upper edge of the strip. Else both are at least so big. */
    boolean exact;

    /** @param lens height above the road in metres, so that the cars in the recordings come out as high as cars are */
    private WideView(double lens, double down, double from, double to, boolean side, boolean carAtRight) {
        this.lens = lens;
        this.down = Math.toRadians(down);
        this.from = from;
        this.to = to;
        this.side = side;
        this.carAtRight = carAtRight;
        for (int row = 0, i = 0; row < H; row++) {
            for (int column = 0; column < W; column++, i++) {
                project((column + 0.5) / W, (row + 0.5) / H);
                double px = x * FROM_W - 0.5;
                double py = y * FROM_H - 0.5;
                int cx = (int) Math.floor(px);
                int cy = (int) Math.floor(py);
                if (cx < 0 || cy < 0 || cx >= FROM_W - 1 || cy >= FROM_H - 1) {
                    at[i] = -1;
                    continue;
                }
                at[i] = cy * FROM_W + cx;
                weight[i] = (byte) ((int) ((px - cx) * 16) << 4 | (int) ((py - cy) * 16));
            }
        }
    }

    /** @return null for a place without such a camera */
    public static WideView of(Place place) {
        switch (place) {
            case FRONT:
                return new WideView(0.68, 24, -22, 34, false, false);
            case REAR:
                // Its roof edge hides everything higher.
                return new WideView(1.2, 48, -16, 42, false, false);
            case LEFT:
                return new WideView(1.1, 42, -22, 36, true, true);
            case RIGHT:
                return new WideView(1.1, 42, -22, 36, true, false);
            default:
                return null;
        }
    }

    /** Where a place in the strip is in the picture; both as shares, the result in x and y. */
    private void project(double column, double row) {
        double turn = Math.toRadians((column * 2 - 1) * SIDE);
        double low = Math.toRadians(from + (to - from) * row);
        double dx = Math.cos(low) * Math.sin(turn);
        double dy = Math.sin(low);
        double dz = Math.cos(low) * Math.cos(turn);
        double cy = Math.cos(down) * dy - Math.sin(down) * dz;
        double cz = Math.sin(down) * dy + Math.cos(down) * dz;
        double flat = Math.sqrt(dx * dx + cy * cy);
        double away = flat < 1e-9 ? 0 : Math.atan2(flat, cz) / (Math.PI / 2) * QUARTER / flat;
        x = 0.5 + dx * away / FROM_W;
        y = 0.5 + cy * away / FROM_H;
    }

    /**
     * @param picture FROM_W * FROM_H points of three bytes
     * @param strip   gets W * H points in the same order of the colours
     */
    public void fill(byte[] picture, byte[] strip) {
        final int row = FROM_W * 3;
        for (int i = 0, o = 0; i < at.length; i++, o += 3) {
            int a = at[i];
            if (a < 0) {
                strip[o] = strip[o + 1] = strip[o + 2] = 0;
                continue;
            }
            a *= 3;
            int right = weight[i] >> 4 & 15;
            int low = weight[i] & 15;
            int d = right * low;
            int c = 16 * low - d;
            int b = 16 * right - d;
            int whole = 256 - b - c - d;
            for (int k = 0; k < 3; k++, a++) {
                strip[o + k] = (byte) ((picture[a] & 0xFF) * whole + (picture[a + 3] & 0xFF) * b
                        + (picture[a + row] & 0xFF) * c + (picture[a + row + 3] & 0xFF) * d >> 8);
            }
        }
    }

    /**
     * How high and wide a thing roughly is that stands on a flat road, from its box in the strip. Good enough to tell a bus from
     * a car, not more: a slope or a cut off box changes it. What is too far away counts as if it stood at {@link #MEASURE_FROM}:
     * what reaches above the horizon is then in truth even bigger.
     */
    void measure(Detection d) {
        double bottom = from + d.bottom * (to - from);
        double ground = Math.tan(Math.toRadians(Math.max(MEASURE_FROM, bottom)));
        tall = (float) (lens * (1 - Math.tan(Math.toRadians(from + d.top * (to - from))) / ground));
        wide = (float) (lens * (d.right - d.left) * Math.toRadians(2 * SIDE) / ground);
        exact = bottom >= MEASURE_FROM && d.top * (to - from) > CUT;
    }

    /**
     * Whether a thing stands near, and before or behind the car also in its way. In the strip, because its lower edge ends in
     * the middle of the picture of the camera, however near a thing is.
     */
    boolean inTheWay(Detection d) {
        double bottom = Math.toRadians(from + d.bottom * (to - from));
        if (bottom <= 0) return false;
        double metres = lens / Math.tan(bottom);
        if (side) return metres <= BESIDE_M;
        return metres <= NEAR_M && across(d.right, metres) > -HALF_CAR && across(d.left, metres) < HALF_CAR;
    }

    /** Metres to the right of the middle of the car. */
    private static double across(float column, double metres) {
        return metres * Math.sin(Math.toRadians((column * 2 - 1) * SIDE));
    }

    boolean aboveHorizon(Detection d) {
        return from + d.bottom * (to - from) <= 0;
    }

    /** How high a box in the strip is, in degrees. */
    float high(Detection d) {
        return (float) ((d.bottom - d.top) * (to - from));
    }

    /** Whether a box in the strip is the own car: the corner of its front beside the mirror, or its tail behind. */
    public boolean ownCar(Detection d, Kind kind) {
        float bottom = (float) (from + d.bottom * (to - from));
        float top = (float) (from + d.top * (to - from));
        boolean big = kind.group == Kind.Group.VEHICLE && !kind.vulnerable || kind.group == Kind.Group.THING;
        boolean person = kind == Kind.PERSON || d.rider;
        if (!side) {
            // Behind it is the own tail. Before it only the road and the own bumper: a vehicle there reaches higher.
            float across = d.right - d.left;
            if (down <= Math.toRadians(40)) return big && across > 0.7f && bottom > 30 && top > -10;
            // The own tail lamp in the lower left corner looks like somebody. It ends below the horizon, so only a child of less
            // than 1.2 m could be hidden in this narrow corner. At the right edge nothing like it was seen.
            return across > 0.45f && bottom > 30 || person && d.left < 0.01f && across < 0.15f && bottom > 39 && top > 0;
        }
        float outer = carAtRight ? d.right : 1 - d.left;
        float inner = carAtRight ? d.left : 1 - d.right;
        if (outer <= 0.977f || bottom <= 25) return false;
        // Lower than the camera there is only a child of less than 1.1 m, and the camera of the front view sees it too.
        if (inner > 0.784f && (top > -1 || person && top > -4 && bottom > 33)) return true;
        // With the mirrors folded in much more of it is seen. So near, any real vehicle reaches higher; a two-wheeler may not.
        return big && (inner > 0.75f && top > 0.7f || inner > 0.64f && bottom > 35 && top > -9);
    }

    /** Changes a box of the strip to the same box in the picture. */
    public void toPicture(Detection d) {
        float left = 1, top = 1, right = 0, bottom = 0;
        for (int i = 0; i < 4 * STEPS; i++) {
            float along = CORNER + (1 - 2 * CORNER) * (i % STEPS) / (STEPS - 1);
            boolean flat = i < 2 * STEPS;
            boolean first = i / STEPS % 2 == 0;
            float column = flat ? d.left + (d.right - d.left) * along : first ? d.left : d.right;
            float row = flat ? first ? d.top : d.bottom : d.top + (d.bottom - d.top) * along;
            project(column, row);
            left = Math.min(left, (float) x);
            right = Math.max(right, (float) x);
            top = Math.min(top, (float) y);
            bottom = Math.max(bottom, (float) y);
        }
        d.left = PostProcess.clamp(left);
        d.top = PostProcess.clamp(top);
        d.right = PostProcess.clamp(right);
        d.bottom = PostProcess.clamp(bottom);
    }
}
