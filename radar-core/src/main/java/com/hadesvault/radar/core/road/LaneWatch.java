/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.road;

/**
 * Follows the lines of {@link LineFinder} from picture to picture and names the two of the own lane. A line counts only after
 * several looks, and not long after the last one. Also learns how far the camera looks down. One thread only.
 */
final class LaneWatch {
    static final class Line {
        /** As in LineFinder. */
        float side, slope, near, far;
        long firstMs, lastMs;
        int seen;
        private boolean matched;

        void begin(long now) {
            side = slope = 0;
            firstMs = now;
            seen = 0;
        }

        /** Place beside the way of the car, so many lengths ahead. */
        float at(float ahead) {
            return side + slope * (ahead - LineFinder.AHEAD);
        }
    }

    private static final int MOST = 8;
    /** Where the places of two pictures are compared, and which line is left and which is right. */
    static final float COMPARE = 3;
    /** From one look to the next a line moves no more than this to its side. */
    private static final float MOVES = 0.6f;
    /** So many looks before a line counts, and how long it may be missing before it is forgotten. */
    static final int SURE = 3;
    static final long KEEP_MS = 700;
    /** Not shown longer than this after the last look that saw it. */
    static final long SHOW_MS = 300;
    /** The newest look counts for so much. */
    private static final float NEWEST = 0.8f;
    /** Two lines nearer or farther than this are no lane. */
    private static final float NARROW = 3, WIDE = 11;
    /** For learning the camera: rows of both lines, the part of each step, and the limits around the start, in degrees. */
    private static final int LONG = 25;
    private static final float LEARN = 0.03f, MOST_OFF = 4;

    /** The first ones are in use; the others wait for the next new line. */
    final Line[] lines = new Line[MOST];
    int count;
    /** Of the own lane; null when not surely seen. */
    Line left, right;
    /** Degrees that the camera looks down. */
    float down = GroundView.DOWN;

    LaneWatch() {
        for (int i = 0; i < MOST; i++) lines[i] = new Line();
    }

    void look(LineFinder f, long now) {
        for (int i = 0; i < count; i++) lines[i].matched = false;
        for (int i = 0; i < f.count; i++) if (f.paint(i)) take(f, i, now);
        int kept = 0;
        for (int i = 0; i < count; i++) {
            Line l = lines[i];
            if (now - l.lastMs > KEEP_MS) continue;
            lines[i] = lines[kept];
            lines[kept++] = l;
        }
        count = kept;
        choose(now);
        learn(f);
    }

    void clear() {
        count = 0;
        left = right = null;
    }

    private void take(LineFinder f, int i, long now) {
        float place = f.side[i] + f.slope[i] * (COMPARE - LineFinder.AHEAD);
        Line best = null;
        float least = MOVES;
        for (int k = 0; k < count; k++) {
            float off = Math.abs(lines[k].at(COMPARE) - place);
            if (lines[k].matched || off > least) continue;
            least = off;
            best = lines[k];
        }
        float part = NEWEST;
        if (best == null) {
            if (count == MOST) return;
            best = lines[count++];
            best.begin(now);
            part = 1;
        }
        best.matched = true;
        best.seen++;
        best.lastMs = now;
        best.side += (f.side[i] - best.side) * part;
        best.slope += (f.slope[i] - best.slope) * part;
        best.near = f.near[i];
        best.far = f.far[i];
    }

    private void choose(long now) {
        left = right = null;
        for (int i = 0; i < count; i++) {
            Line l = lines[i];
            if (l.seen < SURE || now - l.lastMs > SHOW_MS) continue;
            float at = l.at(COMPARE);
            if (at <= 0 && (left == null || at > left.at(COMPARE))) left = l;
            if (at > 0 && (right == null || at < right.at(COMPARE))) right = l;
        }
        if (left == null || right == null) return;
        float wide = right.at(COMPARE) - left.at(COMPARE);
        if (wide >= NARROW && wide <= WIDE) return;
        // One of them is something else; the one that was seen more often stays.
        if (left.seen < right.seen) left = null;
        else right = null;
    }

    /** The lines of a lane are parallel. When they open or close in the view from above, the camera looks down more or less than thought. */
    private void learn(LineFinder f) {
        if (left == null || right == null || !left.matched || !right.matched) return;
        if (left.far - left.near < LONG * GroundView.ROW || right.far - right.near < LONG * GroundView.ROW) return;
        float wide = right.side - left.side;
        float off = (float) Math.toDegrees((right.slope - left.slope) / wide);
        down = Math.max(GroundView.DOWN - MOST_OFF, Math.min(GroundView.DOWN + MOST_OFF, down + LEARN * off));
    }
}
