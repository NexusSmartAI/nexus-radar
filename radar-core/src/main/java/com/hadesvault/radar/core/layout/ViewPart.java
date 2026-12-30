/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.layout;

/**
 * One view inside of a picture. The edges lie on twelfths of the picture, so halves, thirds, quarters and sixths are exact in
 * every size. Does not change.
 */
public final class ViewPart {
    static final int GRID = 12;
    public static final ViewPart WHOLE = new ViewPart(0, 0, GRID, GRID);

    /** In twelfths of the picture. */
    final int left;
    final int top;
    final int right;
    final int bottom;

    ViewPart(int left, int top, int right, int bottom) {
        if (left < 0 || top < 0 || right > GRID || bottom > GRID || left >= right || top >= bottom) {
            throw new IllegalArgumentException("part");
        }
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
    }

    /** The same in thousandths, as the settings keep it: left, top, right, bottom. */
    public int[] thousandths() {
        return new int[]{share(left), share(top), share(right), share(bottom)};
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

    /** Width compared with height, in a picture of this size. */
    public float shape(int width, int height) {
        return (float) (right - left) * width / ((bottom - top) * height);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof ViewPart)) return false;
        ViewPart p = (ViewPart) o;
        return left == p.left && top == p.top && right == p.right && bottom == p.bottom;
    }

    @Override
    public int hashCode() {
        return ((left * GRID + top) * GRID + right) * GRID + bottom;
    }

    @Override
    public String toString() {
        return left + "," + top + "-" + right + "," + bottom;
    }
}
