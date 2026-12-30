/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import com.hadesvault.radar.core.layout.Layout;
import com.hadesvault.radar.core.layout.LayoutChoice;
import com.hadesvault.radar.core.layout.ViewPart;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import java.util.ArrayList;
import java.util.List;

/** One to four frames that the owner moves over the picture when its views have unequal sizes. Free of Android. */
final class Borders {
    /** An edge that comes so near to another one is meant to lie on it, in thousandths. */
    static final int NEAR = 12;
    private static final int TWELFTHS = 12;

    /** Only their parts count. */
    private final List<SourceConfig> frames = new ArrayList<>();
    private int marked;

    /** @param first what Radar has found, or null */
    Borders(LayoutChoice first) {
        if (first != null && first.views.size() <= Layout.MOST) {
            for (LayoutChoice.View v : first.views) {
                int[] p = v.part.thousandths();
                frame(p[0], p[1], p[2], p[3]);
            }
        } else {
            // The most frequent one of this kind: a large picture and a small one.
            frame(0, 0, 667, 1000);
            frame(667, 0, 1000, 500);
        }
    }

    private void frame(int left, int top, int right, int bottom) {
        SourceConfig c = SourceConfig.recorder(Place.FRONT);
        c.laid = true;
        c.partLeft = left;
        c.partTop = top;
        c.partRight = right;
        c.partBottom = bottom;
        frames.add(c);
    }

    int count() {
        return frames.size();
    }

    SourceConfig frame(int i) {
        return frames.get(i);
    }

    int marked() {
        return marked;
    }

    void mark(int i) {
        marked = i;
    }

    SourceConfig now() {
        return frames.get(marked);
    }

    boolean mayAdd() {
        return frames.size() < Layout.MOST;
    }

    void add() {
        frame(350, 350, 650, 650);
        marked = frames.size() - 1;
    }

    boolean mayRemove() {
        return frames.size() > 1;
    }

    void remove() {
        frames.remove(marked);
        marked = Math.max(0, marked - 1);
    }

    /** After the finger has gone up: edges that nearly lie on an even border or on another frame are put there. */
    void snap() {
        SourceConfig c = now();
        int left = near(c.partLeft, true);
        int right = near(c.partRight, true);
        int top = near(c.partTop, false);
        int bottom = near(c.partBottom, false);
        if (right - left >= ViewPart.LEAST) {
            c.partLeft = left;
            c.partRight = right;
        }
        if (bottom - top >= ViewPart.LEAST) {
            c.partTop = top;
            c.partBottom = bottom;
        }
    }

    private int near(int edge, boolean across) {
        int best = edge;
        int by = NEAR + 1;
        for (int i = 0; i < frames.size(); i++) {
            if (i == marked) continue;
            SourceConfig o = frames.get(i);
            for (int e : across ? new int[]{o.partLeft, o.partRight} : new int[]{o.partTop, o.partBottom}) {
                if (Math.abs(e - edge) >= by) continue;
                by = Math.abs(e - edge);
                best = e;
            }
        }
        for (int k = 0; k <= TWELFTHS; k++) {
            int e = Math.round(k * 1000f / TWELFTHS);
            // On the same distance another frame counts more.
            if (Math.abs(e - edge) >= by) continue;
            by = Math.abs(e - edge);
            best = e;
        }
        return best;
    }

    private static ViewPart part(SourceConfig c) {
        return ViewPart.of(c.partLeft, c.partTop, c.partRight, c.partBottom);
    }

    /** What lies in two frames would be seen on two sides of the car. */
    boolean overlap() {
        for (int i = 0; i < frames.size(); i++) {
            for (int k = 0; k < i; k++) if (part(frames.get(i)).overlaps(part(frames.get(k)))) return true;
        }
        return false;
    }

    /** Only without {@link #overlap}. */
    Layout layout() {
        List<ViewPart> parts = new ArrayList<>();
        for (SourceConfig c : frames) parts.add(part(c));
        return Layout.of(parts);
    }
}
