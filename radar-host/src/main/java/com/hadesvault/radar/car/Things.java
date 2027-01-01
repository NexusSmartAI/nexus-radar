/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.around.AroundThing;
import com.hadesvault.radar.core.around.Lane;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

import java.util.Arrays;

/**
 * The list of what is drawn around the car, with the signs for what has no figure. Where each thing stands is the matter of
 * {@link Placed}, and how it looks that of {@link Bodies} and {@link Signs}. No Android classes, and no new memory after the first call.
 */
class Things {
    /** Above this row there is no ground in a usual picture. */
    private static final float HORIZON = 0.35f;
    /** A box of this height is right at the car, as in Thresholds.BIG. */
    private static final float BIG = 0.55f;
    /** Where the sign of "something moved" may stand, in metres to the right and ahead of the middle of the car, the best first. */
    private static final float[][] FRONT = {{0, 5.6f}, {-1.2f, 6}, {1.2f, 6}, {0, 8}}, REAR = {{0, -4.9f}, {-1.2f, -5}, {1.2f, -5}, {0, -6.5f}};
    private static final float[][] ASIDE = {{3, 0}, {3, 1.6f}, {3, -1.6f}, {4.2f, 0}};
    /** And that of the sign that says how many more there are, by the order of Place. */
    private static final float[][] MORE = {{2.2f, 9, -2.2f, 9, 4.4f, 9, -4.4f, 9}, {2.2f, -6.5f, -2.2f, -6.5f, 4.4f, -6.5f, -4.4f, -6.5f},
            {-4.4f, 0, -4.4f, 4, -4.4f, -4}, {4.4f, 0, 4.4f, 4, 4.4f, -4}};
    /** So far aside, and from so far behind it to so far ahead, a two-wheeler or a sign reaches over the road in the drawing, in metres. */
    private static final float REACH = 1.3f, BEHIND = 1.6f, AHEAD = 4;

    /** One object, as it is drawn. All places and sizes are in metres: x to the right of the middle of the own car, y ahead of it. */
    static final class Thing {
        static final long NEVER = Long.MIN_VALUE;

        String source = "";
        int id;
        boolean seen;
        Place place;
        Kind kind;
        AlertLevel level;
        Form form;
        /** Its front, in degrees to the right of the front of the own car: 0, 90, 180 or 270. */
        int turn;
        /** Its middle on the ground. */
        float x, y;
        /** How big it is drawn, and its openings: see {@link AroundThing#openFront}. */
        float wide, along;
        boolean openFront, openRear;
        /** What was open in the drawings before, while it closes: 1 means that it has. */
        boolean wasFront, wasRear;
        float closed = 1;
        /** Half the ground that it needs. */
        float halfW, halfL;
        /** Of one that stands upright: how far its sign is above its place and beside it, in pixels. See {@link Posts}. */
        float up = Float.NaN, lean, toUp, toLean;
        float toX, toY;
        Lane lane;
        /** 1 bright, 0 like the ground. */
        float tone = 1;
        /** Less than 1 while it comes or goes. */
        float there = 1;
        /** How much of the patch of a rough place is drawn, and how much paler it makes the figure: both change slowly. */
        float patchPart, softPart;
        /** Of a figure with a seat: how far it still is from where it belongs, and how fast this gets less. */
        float offX, offY, offVx, offVy;
        /** Where it belonged in the last drawing, and its seat then. */
        float wasX, wasY, seatX, seatY, nowX, nowY;
        /** Nobody sees it at this moment, so only an outline says where it is expected. */
        boolean carried;
        /** And its side is not watched, so nobody will see it soon. */
        boolean lost;
        /** Of that outline, less the longer nobody has seen it. */
        float strength = 1;
        /** Its place is rough: half the sides of the ground where it can be. */
        boolean soft;
        float patchX, patchY;
        /** It had one in the last drawing. */
        boolean patched;
        /** Since when nobody knows whether it is in the own lane, and that this is worth to be shown. */
        long unclearMs = NEVER;
        boolean doubt;
        /** It stands and has no alert, so it is moved slowly. */
        boolean calm;
        /** Metres to the own car. */
        float away;
        /** 1 ahead of the middle of the own car, -1 behind it. */
        int outward;
        /** Where it may be moved to aside when there is little room. */
        float least, most;
    }

    final Thing[] all;
    int count;
    /** For each place, how many were recognised but have no room in the drawing, and the place of the sign for them. */
    final int[] more = new int[Place.values().length];
    final float[] moreX = new float[more.length];
    final float[] moreY = new float[more.length];
    private final int[] moreSpot = new int[more.length];
    /** Something is still on its way to where it belongs. */
    boolean moving;
    /** The place of the sign that something moved. */
    float movedX, movedY;
    boolean moved;

    /** Copies, one for each camera. */
    Scene[] scenes = {};
    long lastMs;
    Stage last;
    /** The colours of the alert. */
    final Light light = new Light();

    Things(int most) {
        all = new Thing[most];
        for (int i = 0; i < most; i++) all[i] = new Thing();
    }

    /** Where the signs for "something moved" and "so many more" stand. */
    final void signs(CarState state) {
        moved = state.moved();
        for (Place p : CarState.SIDES) {
            if (state.side(p).moved) movedSpot(p == Place.FRONT ? FRONT : p == Place.REAR ? REAR : ASIDE, p == Place.LEFT ? -1 : 1);
            moreSpot(p.ordinal());
        }
        if (state.around.moved) movedSpot(FRONT, 1);
    }

    /** It stays where it is until somebody without metal around him comes there. */
    private void moreSpot(int side) {
        float[] spots = MORE[side];
        if (more[side] == 0) moreSpot[side] = 0;
        int at = moreSpot[side];
        for (int i = 0; i < spots.length / 2; i++) {
            int spot = (at + i) % (spots.length / 2);
            if (!open(spots[2 * spot], spots[2 * spot + 1])) continue;
            moreSpot[side] = spot;
            break;
        }
        moreX[side] = spots[2 * moreSpot[side]];
        moreY[side] = spots[2 * moreSpot[side] + 1];
    }

    private boolean open(float x, float y) {
        for (int i = 0; i < count; i++) {
            Thing t = all[i];
            if (!t.form.sign() && t.form != Form.TWO) continue;
            if (Math.abs(t.x - x) < REACH && y - t.y > -BEHIND && y - t.y < AHEAD) return false;
        }
        return true;
    }

    /** The first place where nothing else stands. */
    private void movedSpot(float[][] spots, int side) {
        for (float[] spot : spots) {
            movedX = side * spot[0];
            movedY = spot[1];
            boolean room = true;
            for (int i = 0; i < count; i++) {
                room &= Math.abs(all[i].x - movedX) > all[i].halfW + 0.5f || Math.abs(all[i].y - movedY) > all[i].halfL + 0.5f;
            }
            if (room) return;
        }
        movedX = side * spots[0][0];
        movedY = spots[0][1];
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
}
