/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.layout;

import com.hadesvault.radar.core.source.SourceConfig;

import java.util.Arrays;

/**
 * One view inside of a picture. The edges that Radar finds lie on twelfths of the picture, so halves, thirds, quarters and
 * sixths are exact in every size; the user can also set others. Does not change.
 */
public final class ViewPart {
    static final int GRID = 12;
    public static final ViewPart WHOLE = new ViewPart(0, 0, GRID, GRID);

    /** The smallest side that the user can set, in thousandths; as in the settings. */
    public static final int LEAST = SourceConfig.MIN_PART;

    /** In twelfths of the picture. Of no use when it is not {@link #even}. */
    final int left;
    final int top;
    final int right;
    final int bottom;
    private final int[] thousandths;

    ViewPart(int left, int top, int right, int bottom) {
        if (left < 0 || top < 0 || right > GRID || bottom > GRID || left >= right || top >= bottom) {
            throw new IllegalArgumentException("part");
        }
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        thousandths = new int[]{share(left), share(top), share(right), share(bottom)};
    }

    private ViewPart(int[] thousandths) {
        left = top = right = bottom = -1;
        this.thousandths = thousandths;
    }

    /** With edges that the user has set, in thousandths. */
    public static ViewPart of(int left, int top, int right, int bottom) {
        if (left < 0 || top < 0 || right > 1000 || bottom > 1000 || right - left < LEAST || bottom - top < LEAST) {
            throw new IllegalArgumentException("part");
        }
        int[] all = {left, top, right, bottom};
        int[] twelfths = new int[4];
        for (int i = 0; i < 4; i++) {
            twelfths[i] = Math.round(all[i] * GRID / 1000f);
            if (share(twelfths[i]) != all[i]) return new ViewPart(all);
        }
        return new ViewPart(twelfths[0], twelfths[1], twelfths[2], twelfths[3]);
    }

    /** All edges lie on twelfths. */
    boolean even() {
        return left >= 0;
    }

    /** Both show some of the same things. */
    public boolean overlaps(ViewPart o) {
        int[] a = thousandths;
        int[] b = o.thousandths;
        return a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3];
    }

    /** The same in thousandths, as the settings keep it: left, top, right, bottom. */
    public int[] thousandths() {
        return thousandths.clone();
    }

    private static int share(int twelfths) {
        return Math.round(twelfths * 1000f / GRID);
    }

    /**
     * An edge in points of a picture. A value that means a twelfth is taken as that twelfth, because 333 thousandths of a wide
     * picture are some points beside its third.
     */
    public static int edge(int thousandths, int size) {
        int twelfth = Math.round(thousandths * GRID / 1000f);
        return share(twelfth) == thousandths ? twelfth * size / GRID : (int) ((long) thousandths * size / 1000);
    }

    // Its borders in a picture of this size, for drawing.

    public int x(int width) {
        return edge(thousandths[0], width);
    }

    public int y(int height) {
        return edge(thousandths[1], height);
    }

    public int endX(int width) {
        return edge(thousandths[2], width);
    }

    public int endY(int height) {
        return edge(thousandths[3], height);
    }

    /** Width compared with height, in a picture of this size. */
    public float shape(int width, int height) {
        if (even()) return (float) (right - left) * width / ((bottom - top) * height);
        return (float) (thousandths[2] - thousandths[0]) * width / ((thousandths[3] - thousandths[1]) * height);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ViewPart && Arrays.equals(thousandths, ((ViewPart) o).thousandths);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(thousandths);
    }

    @Override
    public String toString() {
        return even() ? left + "," + top + "-" + right + "," + bottom : Arrays.toString(thousandths);
    }
}
