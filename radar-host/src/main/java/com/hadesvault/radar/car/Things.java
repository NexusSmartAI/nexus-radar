/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.around.Lane;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

import java.util.Arrays;

/**
 * The list of what is drawn around the car, with the signs for what has no figure. Where each thing stands is the matter of
 * {@link Placed}, and how it looks that of {@link Figure}. No Android classes, and no new memory after the first call.
 */
class Things {
    /** Above this row there is no ground in a usual picture. */
    private static final float HORIZON = 0.35f;
    /** A box of this height is right at the car, as in Thresholds.BIG. */
    private static final float BIG = 0.55f;
    /** Sides of the sign that says how many more there are, for the size of the card. */
    static final float MORE_WIDE = 42, MORE_HIGH = 30;
    /** Where the sign of "something moved" may stand, as shares of the way from the lens to the ring, the best first. */
    private static final float[] DEPTHS = {0.6f, 0.75f, 0.45f};

    /** One object, as it is drawn. All places and sizes are in pixels of the surface. */
    static final class Thing {
        static final long NEVER = Long.MIN_VALUE;

        String source = "";
        int id;
        boolean seen;
        Place place;
        Kind kind;
        AlertLevel level;
        Figure figure;
        /** Its front, in degrees to the right of the front of the own car: 0, 90, 180 or 270. */
        int turn;
        /** Its middle; or the place where it stands, when it stands upright. */
        float x, y;
        /** The ground that it needs: to both sides, and up and down from its place. */
        float halfW, up, down;
        float toX, toY;
        Lane lane;
        /** 1 bright, 0 like the ground. */
        float tone = 1;
        /** Less than 1 while it comes or goes. */
        float there = 1;
        /** How much of the patch of a rough place is drawn, and how much paler it makes the figure: both change slowly. */
        float patchPart, softPart;
        /** Of a figure with a seat: how far it still is from where it belongs, in pixels, and how fast this gets less. */
        float offX, offY, offVx, offVy;
        /** Where it belonged in the last drawing, and its seat then, in metres. */
        float wasX, wasY, seatX, seatY, nowX, nowY;
        /** Nobody sees it at this moment, so only an outline says where it is expected. */
        boolean carried;
        /** Of that outline, less the longer nobody has seen it. */
        float strength = 1;
        /** Its place is rough: half the sides of the ground where it can be. */
        boolean soft;
        float patchX, patchY;
        /** It had one in the last drawing, on that surface. */
        boolean patched;
        Stage patchStage;
        /** Since when nobody knows whether it is in the own lane, and that this is worth to be shown. */
        long unclearMs = NEVER;
        boolean doubt;
        /** It stands and has no alert, so it is moved slowly. */
        boolean calm;
        /** Metres a second, only for what is proved to move; else 0. */
        float speed;
        /** Radar cannot see behind it. */
        boolean hides;
        /** Metres to the own car. */
        float away;
        /** 1 behind the middle of the own car, -1 before it. */
        int outward;
        /** Where it may be moved to aside when there is little room. */
        float least, most;

        float left() {
            return x - halfW;
        }

        float top() {
            return y - up;
        }
    }

    final Thing[] all;
    int count;
    /** For each place, how many were recognised but have no room in the drawing, and the middle of the sign for them. */
    final int[] more = new int[Place.values().length];
    final float[] moreX = new float[more.length];
    final float[] moreY = new float[more.length];
    /** Something is still on its way to where it belongs. */
    boolean moving;
    /** The middle of the sign that something moved. */
    float movedX, movedY;
    boolean moved;

    /** Copies, one for each camera. */
    Scene[] scenes = {};
    long lastMs;
    Stage last;

    Things(int most) {
        all = new Thing[most];
        for (int i = 0; i < most; i++) all[i] = new Thing();
    }

    /** Where the signs for "something moved" and "so many more" stand. */
    final void signs(CarState state, Stage s) {
        moved = state.moved();
        for (Place p : CarState.SIDES) {
            if (state.side(p).moved) movedSpot(p, s);
            if (more[p.ordinal()] > 0) moreSpot(p, s);
        }
        if (state.around.moved) movedSpot(Place.FRONT, s);
    }

    /** The scenes belong to another thread. */
    final void copy(CarState state) {
        int n = state.cameras.size();
        if (scenes.length < n) {
            int had = scenes.length;
            scenes = Arrays.copyOf(scenes, n);
            for (int c = had; c < n; c++) scenes[c] = new Scene();
        }
        for (int c = 0; c < scenes.length; c++) {
            Scene from = c < n ? state.cameras.get(c).scene : null;
            if (from == null) scenes[c].count = 0;
            else from.copyTo(scenes[c]);
        }
    }

    final Thing find(int kept, String source, int id) {
        for (int i = 0; i < kept; i++) {
            if (!all[i].seen && all[i].id == id && all[i].source.equals(source)) return all[i];
        }
        return null;
    }

    /** Keeps the order. @return how many of the first ones are left */
    final int dropUnseen(int upTo) {
        int n = 0;
        int left = 0;
        for (int i = 0; i < count; i++) {
            Thing t = all[i];
            if (!t.seen) continue;
            if (i < upTo) left++;
            all[i] = all[n];
            all[n++] = t;
        }
        count = n;
        return left;
    }

    /** 1: right at the car, 0: far away. */
    static float near(Kind kind, float left, float top, float right, float bottom) {
        float size = Math.max(bottom - top, 0.75f * (right - left)) * kind.sizeFactor;
        return Math.max(share((bottom - HORIZON) / (1 - HORIZON)), share(size / BIG));
    }

    private static float share(float v) {
        return Math.max(0, Math.min(1, v));
    }

    /** In a corner of that side, the one where it covers less. */
    private void moreSpot(Place p, Stage s) {
        float w = moreWide(s) / 2 + 2;
        float h = moreHigh(s) / 2 + 2;
        boolean aside = Stage.aside(p);
        float edge = 9 * s.size;
        // On the whole screen the keys of the launcher are in the corners.
        float far = s.full ? 0.55f * s.ringRx : s.width / 2f - w - edge;
        float y = p == Place.REAR ? s.bottom - h - (s.full ? 3 : 1) * edge : p == Place.FRONT ? h + (s.full ? 5 : 1) * edge
                : s.ringY(s.middle(p) + (p == Place.LEFT ? 1 : -1) * s.half(p), 1) - h - s.ringWidth;
        y = Math.max(h, Math.min(s.bottom - h, y));
        float x = aside ? Math.max(w, Math.min(s.width - w, s.ringX + s.ringRx * (p == Place.LEFT ? -1 : 1))) : s.ringX + (s.full ? -far : far);
        if (!aside && covers(x, y, w, h) > covers(2 * s.ringX - x, y, w, h)) x = 2 * s.ringX - x;
        for (int o = 0; o < p.ordinal(); o++) {
            // On a small surface the signs of two sides stand below each other.
            if (more[o] > 0 && Math.abs(moreX[o] - x) < 2 * w && Math.abs(moreY[o] - y) < 2 * h) y = moreY[o] + (p == Place.REAR ? -2 : 2) * h;
        }
        moreX[p.ordinal()] = x;
        moreY[p.ordinal()] = y;
    }

    static float moreWide(Stage s) {
        return Math.max(MORE_WIDE * s.size, 2.2f * s.least);
    }

    static float moreHigh(Stage s) {
        return Math.max(MORE_HIGH * s.size, 1.4f * s.least);
    }

    /** Pixels for one unit of the sign that something moved. */
    static float movedScale(Stage s) {
        return Math.max(0.7f, s.size);
    }

    /** On the axis of the view, or beside it when something found is there. */
    private void movedSpot(Place p, Stage s) {
        float w = Figure.MOVED.halfWidth * movedScale(s);
        float h = Figure.MOVED.halfLength * movedScale(s);
        float least = Float.MAX_VALUE;
        for (int n = 0; n < 5 * DEPTHS.length; n++) {
            float at = s.middle(p) + (n % 5 + 1) / 2 * (n % 2 == 0 ? 1 : -1) * s.half(p) * 0.4f;
            float deep = DEPTHS[n / 5];
            float x = s.lensX(p) + (s.ringX(at, 1) - s.lensX(p)) * deep;
            float y = s.lensY(p) + (s.ringY(at, 1) - s.lensY(p)) * deep;
            x = Math.max(w + 2, Math.min(s.width - w - 2, x));
            y = Math.max(h + 2, Math.min(s.bottom - h - 2, y));
            float bad = covers(x, y, w, h);
            bad += shared(x, y, w, h, s.x - Stage.CAR_WIDE * s.metre, s.y - Stage.CAR_LONG * s.metre, s.x + Stage.CAR_WIDE * s.metre,
                    s.y + Stage.CAR_LONG * s.metre);
            if (bad >= least) continue;
            least = bad;
            movedX = x;
            movedY = y;
            if (bad == 0) return;
        }
    }

    private float covers(float x, float y, float w, float h) {
        float sum = 0;
        for (int i = 0; i < count; i++) sum += shared(x, y, w, h, all[i].left(), all[i].top(), all[i].x + all[i].halfW, all[i].y + all[i].down);
        return sum;
    }

    private static float shared(float x, float y, float w, float h, float l, float t, float r, float b) {
        float wide = Math.min(x + w, r) - Math.max(x - w, l);
        float high = Math.min(y + h, b) - Math.max(y - h, t);
        return wide <= 0 || high <= 0 ? 0 : wide * high;
    }
}
