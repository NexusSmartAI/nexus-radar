/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.layout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** How the views lie in the picture of a recorder, as far as it was found. Does not change. */
public final class Layout {
    /** Below this nobody may take it as found: the user is asked how the picture is divided. */
    public static final float SURE = 0.5f;
    /** Views that can be used: one for each side of the car. */
    public static final int MOST = 4;

    /** With a picture in them, row by row from the upper left. */
    public final List<ViewPart> views;
    /** Black in all pictures: a place without a camera, or a camera that gives nothing. Never a view. */
    public final List<ViewPart> empty;
    /** 0: a guess, 1: every test was clear. */
    public final float sure;

    Layout(List<ViewPart> views, List<ViewPart> empty, float sure) {
        this.views = Collections.unmodifiableList(sorted(views));
        this.empty = Collections.unmodifiableList(sorted(empty));
        this.sure = sure;
    }

    /** What the user has chosen: so many columns and rows of the same size, at most four each. */
    public static Layout grid(int columns, int rows) {
        if (columns < 1 || rows < 1 || columns > 4 || rows > 4) throw new IllegalArgumentException("grid");
        List<ViewPart> all = new ArrayList<>();
        int w = ViewPart.GRID / columns;
        int h = ViewPart.GRID / rows;
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < columns; x++) all.add(new ViewPart(x * w, y * h, (x + 1) * w, (y + 1) * h));
        }
        return new Layout(all, Collections.emptyList(), 1);
    }

    /** What the user has drawn: one to four views, and none of them lies over another one. */
    public static Layout of(List<ViewPart> views) {
        if (views.isEmpty() || views.size() > MOST) throw new IllegalArgumentException("views");
        for (ViewPart a : views) {
            for (ViewPart b : views) if (a != b && a.overlaps(b)) throw new IllegalArgumentException("one over another");
        }
        return new Layout(views, Collections.emptyList(), 1);
    }

    public boolean isSure() {
        return sure >= SURE;
    }

    /** The same division, whatever is black in it. */
    boolean sameParts(Layout o) {
        return all().equals(o.all());
    }

    private List<ViewPart> all() {
        List<ViewPart> out = new ArrayList<>(views);
        out.addAll(empty);
        return sorted(out);
    }

    private static List<ViewPart> sorted(List<ViewPart> in) {
        List<ViewPart> out = new ArrayList<>(in);
        out.sort((a, b) -> {
            int[] p = a.thousandths();
            int[] q = b.thousandths();
            return p[1] != q[1] ? p[1] - q[1] : p[0] - q[0];
        });
        return out;
    }

    @Override
    public String toString() {
        return views + (empty.isEmpty() ? "" : " empty " + empty) + " " + Math.round(sure * 100) + "%";
    }
}
