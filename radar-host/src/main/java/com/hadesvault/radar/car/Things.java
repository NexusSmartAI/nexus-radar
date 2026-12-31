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
 * Where the seen objects stand around the car, how they are turned and how big they are. How they look is the matter of
 * {@link Figure}. Rough: a box in a picture is no measurement, so nothing here is a distance.
 *
 * <p>Boxes are shares of the picture as the driver has confirmed it: upright, and left and right as seen from his seat when
 * he looks out to that side. The turn and the mirror of SourceConfig are done before the detector gets the picture, so they
 * must not be done again here. Then the right edge of the picture is
 * <ul><li>FRONT: the right side of the car,
 * <li>REAR: also the right side, as in every mirror and reversing picture,
 * <li>LEFT: the front, because the camera looks to the left,
 * <li>RIGHT: the rear, because it looks to the right,
 * <li>TOP: the right side; the front is at the upper edge.</ul>
 * Something is drawn nearer when its box is big or reaches far down in the picture; the nearer answer counts.
 *
 * <p>No Android classes, and no new memory after the first call.
 */
class Things {
    /** On each side, the most urgent and then the nearest first. For the others there is only a number. */
    static final int LIMIT = 3;
    private static final int LIMIT_LITTLE = 2;
    /** The four sides, and twice as many in the view from above, which shows all of them. */
    private static final int MOST = 6 * LIMIT;
    /** Above this row there is no ground in a usual picture. */
    private static final float HORIZON = 0.35f;
    /** A box of this height is right at the car, as in Thresholds.BIG. */
    private static final float BIG = 0.55f;
    private static final float FOLLOW_MS = 250;
    /** Free ground between the car and the nearest thing, and between a thing and the edge. */
    private static final float GAP = 8;
    /** Where the sign of "something moved" may stand, as shares of the cone, the best first. */
    private static final float[] DEPTHS = {0.56f, 0.78f, 0.34f};
    /** Around a figure, for its outline. */
    static final float PAD = 12;
    /** Only a near thing has a word: from here on, and then until it is this far away again, so that the word does not blink. */
    private static final float NAMED = 0.5f;
    private static final float NAMED_BEFORE = 0.4f;

    /** Sides of the sign that says how many more there are, in heights of the smallest text. */
    private static final float MORE = 2;

    /** One object, as it is drawn. */
    static final class Thing {
        String source = "";
        int id;
        boolean seen;
        Place place;
        Kind kind;
        AlertLevel level;
        Figure figure;
        /** Its front, in degrees to the right of the front of the own car. */
        float turn;
        float scale;
        /** Middle and half sides of the ground it needs with its outline. */
        float x, y, halfW, halfH;
        float toX, toY;
        /** So near that a word says what it is. */
        boolean named;
        /** The word stood there in the last drawing. Written by {@link Tags}. */
        boolean tagged;
        // Only with places in metres, see Placed.
        /** Null where only the side is known. */
        Lane lane;
        /** 1 bright, 0 like the ground. */
        float tone = 1;
        static final long NEVER = Long.MIN_VALUE;
        /** Since when nobody knows whether it is in the own lane, and that this is worth a sign. */
        long unclearMs = NEVER;
        boolean doubt;
        /** It stands and has no alert, so it is moved slowly. */
        boolean calm;
        /** Its place is rough. */
        boolean soft;
        /** An arrow before it: it comes towards us. */
        boolean arrow;
        /** The figure stands so far below the middle of its ground, because the arrow needs room. */
        float shift;
        /** Metres to the own car. */
        float away;
        /** 1 behind the middle of the own car, -1 before it. */
        int outward;
        /** Where it may be moved to when there is little room: along the road from the own car, and aside. */
        float nearest, least, most;

        float left() {
            return x - halfW;
        }

        float top() {
            return y - halfH;
        }
    }

    final Thing[] all;
    int count;
    /** For each place, how many were recognised but have no room in the drawing, and where the sign for them stands. */
    final int[] more = new int[Place.values().length];
    final float[] moreX = new float[more.length];
    final float[] moreY = new float[more.length];
    /** Something is still on its way to where it belongs. */
    boolean moving;
    /** Upper left corner of the sign that something moved. */
    float movedX, movedY;
    boolean moved;

    /** Copies, one for each camera, and which of its things comes next. */
    Scene[] scenes = {};
    private int[] next = {};
    private final int[] perSide = new int[more.length];
    long lastMs;
    Stage last;

    Things() {
        this(MOST);
    }

    Things(int most) {
        all = new Thing[most];
        for (int i = 0; i < most; i++) all[i] = new Thing();
    }

    /** @param now for the smooth movement; any clock that goes on */
    void update(CarState state, Stage stage, long now) {
        float part = 1 - (float) Math.exp(-Math.max(0, now - lastMs) / FOLLOW_MS);
        lastMs = now;
        // Another size has other places.
        boolean anew = stage != last;
        last = stage;
        for (int i = 0; i < count; i++) all[i].seen = false;
        for (int i = 0; i < perSide.length; i++) perSide[i] = more[i] = 0;
        int kept = count;
        int most = stage.little ? LIMIT_LITTLE : LIMIT;
        copy(state);
        // Two cameras can look to the same side, so the most urgent of all of them comes first.
        for (int c = mostUrgent(); c >= 0; c = mostUrgent()) {
            CarState.Camera camera = state.cameras.get(c);
            Scene scene = scenes[c];
            int i = next[c]++;
            int at = i * 4;
            if (camera.onlyUrgent && scene.levels[i] == AlertLevel.NONE) continue;
            // A sign stands beside the road or above it; from above it says nothing. It is named in the live picture.
            if (scene.kinds[i].group == Kind.Group.SIGN) continue;
            // An alert about it is told, so then it is drawn as well.
            if (camera.place == Place.TOP && scene.levels[i] == AlertLevel.NONE && Scene.ownCar(scene.kinds[i], scene.boxes[at], scene.boxes[at + 1],
                    scene.boxes[at + 2], scene.boxes[at + 3])) continue;
            int side = camera.place.ordinal();
            if (perSide[side] == (camera.place == Place.TOP ? 2 * most : most)) {
                more[side]++;
                continue;
            }
            perSide[side]++;
            Thing t = find(kept, camera.id, scene.ids[i]);
            boolean fresh = t == null || t.place != camera.place;
            if (t == null) {
                // Things that have gone are still in the list. Without them there is always room.
                if (count == all.length) kept = dropUnseen(kept);
                t = all[count++];
                t.source = camera.id;
                t.id = scene.ids[i];
                t.turn = 0;
                t.named = t.tagged = false;
            }
            t.seen = true;
            t.place = camera.place;
            t.kind = scene.kinds[i];
            t.level = scene.levels[i];
            t.figure = Figure.of(t.kind);
            t.named = t.level != AlertLevel.NONE
                    || near(t.kind, scene.boxes[at], scene.boxes[at + 1], scene.boxes[at + 2], scene.boxes[at + 3])
                    >= (t.named ? NAMED_BEFORE : NAMED);
            aim(t, stage, scene.boxes, at);
            // At once: the first sight must not wait for a nice movement.
            if (fresh) t.x = Float.NaN;
        }
        dropUnseen(count);
        urgentFirst();
        for (int i = 0; i < count; i++) apart(i, stage);
        moving = false;
        for (int i = 0; i < count; i++) {
            Thing t = all[i];
            if (anew || Float.isNaN(t.x) || Math.hypot(t.toX - t.x, t.toY - t.y) * stage.unit < 1) {
                t.x = t.toX;
                t.y = t.toY;
            } else {
                t.x += (t.toX - t.x) * part;
                t.y += (t.toY - t.y) * part;
                moving = true;
            }
        }
        signs(state, stage);
    }

    /** Where the signs for "something moved" and "so many more" stand. */
    final void signs(CarState state, Stage stage) {
        moved = state.moved();
        for (Place p : CarState.SIDES) {
            if (state.side(p).moved) movedSpot(p, stage);
        }
        if (state.around.moved) movedSpot(Place.TOP, stage);
        for (Place p : CarState.SIDES) {
            if (more[p.ordinal()] > 0) moreSpot(p, stage);
        }
        if (more[Place.TOP.ordinal()] > 0) moreSpot(Place.TOP, stage);
    }

    /** The scenes belong to another thread. */
    final void copy(CarState state) {
        int n = state.cameras.size();
        if (scenes.length < n) {
            int had = scenes.length;
            scenes = Arrays.copyOf(scenes, n);
            next = new int[n];
            for (int c = had; c < n; c++) scenes[c] = new Scene();
        }
        for (int c = 0; c < scenes.length; c++) {
            next[c] = 0;
            Scene from = c < n ? state.cameras.get(c).scene : null;
            if (from == null) scenes[c].count = 0;
            else from.copyTo(scenes[c]);
        }
    }

    /** The camera with the most urgent thing that is still to come, or -1. In each scene they are in this order already. */
    private int mostUrgent() {
        int best = -1;
        for (int c = 0; c < scenes.length; c++) {
            if (next[c] < scenes[c].count && (best < 0 || moreUrgent(c, best))) best = c;
        }
        return best;
    }

    private boolean moreUrgent(int a, int b) {
        int level = scenes[a].levels[next[a]].compareTo(scenes[b].levels[next[b]]);
        return level != 0 ? level > 0 : near(scenes[a], next[a]) > near(scenes[b], next[b]);
    }

    private static float near(Scene s, int i) {
        return near(s.kinds[i], s.boxes[i * 4], s.boxes[i * 4 + 1], s.boxes[i * 4 + 2], s.boxes[i * 4 + 3]);
    }

    /** So that the urgent ones get their right place, and the others move aside. Those of one level keep their order. */
    private void urgentFirst() {
        for (int i = 1; i < count; i++) {
            Thing t = all[i];
            int at = i;
            for (; at > 0 && t.level.compareTo(all[at - 1].level) > 0; at--) all[at] = all[at - 1];
            all[at] = t;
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

    private static void aim(Thing t, Stage s, float[] boxes, int at) {
        float l = boxes[at];
        float top = boxes[at + 1];
        float r = boxes[at + 2];
        float b = boxes[at + 3];
        boolean aside = Stage.aside(t.place);
        // Beside the car nearly everything stands or drives along it.
        boolean across = !aside && t.kind != Kind.PERSON && t.kind.group != Kind.Group.THING
                && r - l > (b - top) * (t.turn != 0 ? 1.1f : 1.35f);
        t.turn = across ? 90 : 0;
        size(t, s, across);
        // -1 at the left edge of the picture, 1 at the right one.
        float side = Math.max(-1, Math.min(1, l + r - 1));
        if (t.place == Place.TOP) {
            t.toX = (l + r - 1) * Math.min(s.right, s.bottom);
            t.toY = (top + b - 1) * Math.min(s.right, s.bottom);
            aroundCar(t);
        } else {
            float half = aside ? t.halfW : t.halfH;
            float room = (aside ? s.right : s.bottom) - (aside ? Stage.CAR_SIDE : Stage.CAR_END);
            room = Math.min(room, s.depth(t.place) + GAP);
            float far = half + GAP + (1 - near(t.kind, l, top, r, b)) * Math.max(0, room - 2 * half - 2 * GAP);
            int way = t.place == Place.LEFT ? side > 0 ? -1 : 1 : side < 0 ? -1 : 1;
            // The cone is narrow at the lens, but the car is as wide there as anywhere.
            float beside = way * Math.abs(side) * (40 + 0.8f * s.half(t.place, Math.min(far, s.depth(t.place)), way));
            switch (t.place) {
                case FRONT: t.toX = beside; t.toY = -Stage.CAR_END - far; break;
                case REAR: t.toX = beside; t.toY = Stage.CAR_END + far; break;
                case LEFT: t.toX = -Stage.CAR_SIDE - far; t.toY = beside; break;
                default: t.toX = Stage.CAR_SIDE + far; t.toY = beside; break;
            }
        }
        inside(t, s);
    }

    /** So big that it fits between the car and the edge. @param across turned by a quarter */
    private static void size(Thing t, Stage s, boolean across) {
        if (s.little) {
            t.halfW = t.halfH = s.plate / 2 + 6;
            t.scale = 0;
            return;
        }
        float w = t.figure.halfWidth;
        float h = t.figure.halfLength;
        t.scale = t.figure.scale * Figure.size(t.kind);
        boolean aside = Stage.aside(t.place);
        float room = (aside ? s.right - Stage.CAR_SIDE : s.bottom - Stage.CAR_END) - 2 * PAD - 2 * GAP;
        float deep = aside || across ? w : h;
        // A little less than all of the room, so that near and far still look different.
        if (2 * deep * t.scale > 0.75f * room) t.scale = Math.max(0.3f, 0.75f * room / (2 * deep));
        t.halfW = (across ? h : w) * t.scale + PAD;
        t.halfH = (across ? w : h) * t.scale + PAD;
    }

    /** From the picture from above: nothing is drawn on the own car. */
    private static void aroundCar(Thing t) {
        float overX = Stage.CAR_SIDE + t.halfW + GAP - Math.abs(t.toX);
        float overY = Stage.CAR_END + t.halfH + GAP - Math.abs(t.toY);
        if (overX <= 0 || overY <= 0) return;
        if (overX < overY) t.toX += t.toX < 0 ? -overX : overX;
        else t.toY += t.toY < 0 ? -overY : overY;
    }

    private static void inside(Thing t, Stage s) {
        t.toX = Math.max(s.left + t.halfW + 4, Math.min(s.right - t.halfW - 4, t.toX));
        t.toY = Math.max(s.top + t.halfH + 4, Math.min(s.bottom - t.halfH - 4, t.toY));
    }

    /**
     * Moves a thing sideways to the next free place when a more urgent or an older one stands there, because two figures on
     * each other show nothing. When a side is full, it stays.
     */
    private void apart(int i, Stage s) {
        Thing t = all[i];
        boolean aside = Stage.aside(t.place);
        float step = (aside ? t.halfH : t.halfW) / 3;
        float most = (aside ? s.bottom - t.halfH : s.right - t.halfW) - 4;
        float middle = aside ? t.toY : t.toX;
        for (int n = 0; n * step <= 2 * most + 2 * step; n++) {
            // To both sides in turn, first away from the middle of the car.
            for (int way = middle < 0 ? -1 : 1, k = 0; k < (n == 0 ? 1 : 2); k++, way = -way) {
                float to = middle + way * n * step;
                if (Math.abs(to) > most || !free(i, aside ? t.toX : to, aside ? to : t.toY)) continue;
                if (aside) t.toY = to;
                else t.toX = to;
                return;
            }
        }
    }

    /** Whether this thing would lie on none before it, and in the view from above not on the car. */
    private boolean free(int i, float x, float y) {
        Thing t = all[i];
        if (Math.abs(x) < t.halfW + Stage.CAR_SIDE && Math.abs(y) < t.halfH + Stage.CAR_END) return false;
        for (int k = 0; k < i; k++) {
            Thing o = all[k];
            if (Math.abs(x - o.toX) < t.halfW + o.halfW + 4 && Math.abs(y - o.toY) < t.halfH + o.halfH + 4) return false;
        }
        return true;
    }

    /** How much of the things, of the own car and of the edge lies under a square. */
    private float covers(float x, float y, float size, Stage s) {
        float sum = size * size - shared(x, y, size, s.left, s.top, s.right, s.bottom);
        sum += shared(x, y, size, -Stage.CAR_SIDE, -Stage.CAR_END, Stage.CAR_SIDE, Stage.CAR_END);
        for (int i = 0; i < count; i++) {
            Thing t = all[i];
            sum += shared(x, y, size, t.left(), t.top(), t.x + t.halfW, t.y + t.halfH);
        }
        return sum < 1 ? 0 : sum;
    }

    /** How much of what was found lies in this part of the picture. */
    float under(float l, float t, float r, float b) {
        float sum = 0;
        for (int i = 0; i < count; i++) {
            Thing o = all[i];
            float w = Math.min(r, o.x + o.halfW) - Math.max(l, o.left());
            float h = Math.min(b, o.y + o.halfH) - Math.max(t, o.top());
            if (w > 0 && h > 0) sum += w * h;
        }
        return sum;
    }

    private static float shared(float x, float y, float size, float l, float t, float r, float b) {
        float w = Math.min(x + size, r) - Math.max(x, l);
        float h = Math.min(y + size, b) - Math.max(y, t);
        return w <= 0 || h <= 0 ? 0 : w * h;
    }

    /** Sides of that sign. */
    static float moreSize(Stage s) {
        return MORE * s.least;
    }

    /** At the far edge of the side, where it covers least; for the view from above in a corner. */
    private void moreSpot(Place p, Stage s) {
        float size = moreSize(s);
        float least = Float.MAX_VALUE;
        for (int n = 0; n < 18; n++) {
            float off = (n % 9 + 1) / 2 * (n % 2 == 0 ? 1 : -1) * size * 0.8f;
            float in = 4 + n / 9 * size;
            float x = p == Place.LEFT ? s.left + in : p == Place.RIGHT ? s.right - in - size : off - size / 2;
            float y = p == Place.FRONT ? s.top + in : p == Place.REAR ? s.bottom - in - size : off - size / 2;
            if (p == Place.TOP) {
                x = n % 2 == 0 ? s.right - in - size : s.left + in;
                y = n % 9 < 4 ? s.top + 4 + n % 9 / 2 * size : s.bottom - 4 - (n % 9 / 2 - 1) * size;
            }
            x = Math.max(s.left + 2, Math.min(s.right - size - 2, x));
            y = Math.max(s.top + 2, Math.min(s.bottom - size - 2, y));
            float bad = covers(x, y, size, s);
            if (moved) bad += shared(x, y, size, movedX, movedY, movedX + movedSize(s), movedY + movedSize(s));
            // The sides before this one, in the order of update.
            for (int i = 0; i < p.ordinal(); i++) {
                if (more[i] > 0) bad += shared(x, y, size, moreX[i], moreY[i], moreX[i] + size, moreY[i] + size);
            }
            if (bad >= least) continue;
            least = bad;
            moreX[p.ordinal()] = x;
            moreY[p.ordinal()] = y;
            if (bad == 0) return;
        }
    }

    /** Sides of the sign that something moved. */
    static float movedSize(Stage s) {
        return s.little ? s.plate : 2 * (Figure.MOVED.halfWidth * Figure.MOVED.scale + PAD);
    }

    /** On the axis of the cone, or beside it when something found is there. */
    private void movedSpot(Place p, Stage s) {
        float size = movedSize(s);
        float least = Float.MAX_VALUE;
        for (int n = 0; n < 7 * DEPTHS.length; n++) {
            float off = (n % 7 + 1) / 2 * (n % 2 == 0 ? 1 : -1) * size * 0.55f;
            float x;
            float y;
            if (p == Place.TOP) {
                x = off * 1.6f;
                y = -Stage.CAR_END - (s.bottom - Stage.CAR_END) / 2;
            } else {
                float deep = Math.max(size * 0.75f, s.depth(p) * DEPTHS[n / 7]);
                x = Stage.aside(p) ? Stage.lensX(p) + (p == Place.LEFT ? -deep : deep) : off;
                y = Stage.aside(p) ? Stage.lensY(p) + off : Stage.lensY(p) + (p == Place.FRONT ? -deep : deep);
            }
            x = Math.max(s.left + 2, Math.min(s.right - size - 2, x - size / 2));
            y = Math.max(s.top + 2, Math.min(s.bottom - size - 2, y - size / 2));
            float bad = covers(x, y, size, s);
            if (bad >= least) continue;
            least = bad;
            movedX = x;
            movedY = y;
            if (bad == 0) return;
        }
    }
}
