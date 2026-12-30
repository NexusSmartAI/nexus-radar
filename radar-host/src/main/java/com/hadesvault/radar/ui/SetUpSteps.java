/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import com.hadesvault.radar.core.detect.LensShape;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import java.util.ArrayList;
import java.util.List;

/** The steps of the camera set-up. Free of Android. */
final class SetUpSteps {
    enum Step { PART, ANCHOR, VIEW, PLACE, TURN, AREA, LINES, CHECK }

    private static final int MIN_PART = SourceConfig.MIN_PART;

    private SetUpSteps() {
    }

    /** Depends on the kind of source and on its place. */
    static List<Step> of(SourceConfig c) {
        List<Step> out = new ArrayList<>();
        if (c.isScreen()) {
            out.add(Step.PART);
            out.add(Step.ANCHOR);
        }
        // The mirroring and the lens of the first player are known, those of another recorder were said by the owner.
        if (c.isRecorder() && c.laid) out.add(Step.VIEW);
        if (!c.isRecorder()) { // Its places are known, or were said for the whole picture.
            out.add(Step.PLACE);
            out.add(Step.TURN);
        }
        if (c.place != Place.INSIDE) out.add(Step.AREA);
        // The horizon can only be seen in a picture that looks to one side.
        if (c.place != Place.INSIDE && c.place != Place.TOP) out.add(Step.LINES);
        out.add(Step.CHECK);
        return out;
    }

    /** @param by 1 or -1. @return null before the first and after the last step */
    static Step move(SourceConfig c, Step now, int by) {
        List<Step> all = of(c);
        int i = all.indexOf(now) + by;
        return i < 0 || i >= all.size() ? null : all.get(i);
    }

    /** What to open in this step. The part and its fixed place are chosen on the whole, unturned screen. */
    static SourceConfig trial(SourceConfig c, Step step) {
        SourceConfig t = c.copy();
        if (step != Step.PART && step != Step.ANCHOR) return t;
        t.turn = 0;
        t.mirror = false;
        t.partLeft = 0;
        t.partTop = 0;
        t.partRight = 1000;
        t.partBottom = 1000;
        return t;
    }

    /** What the frame on the picture moves: the part itself or its fixed place. Write it back with {@link #frame}. */
    static SourceConfig framed(SourceConfig c, Step step) {
        return step == Step.ANCHOR ? c.anchorArea() : c;
    }

    static void frame(SourceConfig c, Step step, SourceConfig framed) {
        if (step == Step.ANCHOR) c.anchorArea(framed);
    }

    /** The first free ID for a part of the screen. */
    static String newScreen(List<SourceConfig> sources) {
        for (int n = 1; ; n++) {
            String id = SourceConfig.SCREEN + n;
            boolean used = false;
            for (SourceConfig c : sources) used |= c.id.equals(id);
            if (!used) return id;
        }
    }

    /** Makes the screen part bigger or smaller at one edge, or moves the edge; the other edges stay. */
    static void partLeft(SourceConfig c, int v) {
        c.partLeft = limit(v, 0, c.partRight - MIN_PART);
    }

    static void partTop(SourceConfig c, int v) {
        c.partTop = limit(v, 0, c.partBottom - MIN_PART);
    }

    static void partRight(SourceConfig c, int v) {
        c.partRight = limit(v, c.partLeft + MIN_PART, 1000);
    }

    static void partBottom(SourceConfig c, int v) {
        c.partBottom = limit(v, c.partTop + MIN_PART, 1000);
    }

    /** One after the other: normal, wide, very wide. */
    static LensShape nextLens(LensShape now) {
        return now.kind == LensShape.Kind.NORMAL ? LensShape.WIDE
                : now.kind == LensShape.Kind.WIDE ? LensShape.FISHEYE : LensShape.NORMAL;
    }

    /** Smallest distance between the two lines, in percent of the height. */
    static final int LINE_GAP = 5;

    /** Moves the horizon, but never over the ground line. SourceConfig.clean() would remove that one. */
    static void horizon(SourceConfig c, int v) {
        c.horizon = limit(v, 0, c.markRow == SourceConfig.NO_LINE ? 90 : Math.min(90, c.markRow - LINE_GAP));
    }

    /** Only with a horizon. */
    static void mark(SourceConfig c, int v) {
        if (c.horizon != SourceConfig.NO_LINE) c.markRow = limit(v, c.horizon + LINE_GAP, 100);
    }

    /** Puts the two lines to a place from which they are easy to move, or removes them. */
    static void lines(SourceConfig c, boolean on) {
        c.horizon = on ? 40 : SourceConfig.NO_LINE;
        c.markRow = on ? 75 : SourceConfig.NO_LINE;
    }

    static int limit(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
