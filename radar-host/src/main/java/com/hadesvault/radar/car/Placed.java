/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.around.Around;
import com.hadesvault.radar.core.around.AroundThing;
import com.hadesvault.radar.core.around.Lane;
import com.hadesvault.radar.core.around.Traffic;
import com.hadesvault.radar.core.around.Way;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

/**
 * The same as {@link Things}, for cameras that give places in metres: one figure for each thing, however many cameras see it, at its
 * place and in its lane. A mark of a picture that has no place in metres is still drawn, roughly, at its side. When there is no
 * room, the nearest ones and those with an alert are drawn and the others are counted.
 */
final class Placed extends Things {
    private static final int MOST = 24;
    /** The car ends here, in metres from its middle. */
    private static final float END = 2.1f, SIDE = 0.85f;
    /** Two things change their order in the list only when the difference is bigger, in metres. */
    private static final float ORDER = 0.5f;
    /** So slowly a figure follows its thing. One that stands only seems to move, because the next look puts it a little elsewhere. */
    private static final float FOLLOW_MS = 120, CALM_MS = 700;
    /** So slowly it gets brighter or paler: a jam of figures that blink says nothing. */
    private static final float FADE_MS = 500;
    /** An unclear lane is worth a sign after so long, and only while the car drives: in a queue it helps nobody. */
    private static final long DOUBT_MS = 1000;
    /** Longer than any car, in metres. */
    private static final float LONG = 6;
    /** So much smaller than true to scale is a figure at most; and it is never smaller than so many units. */
    private static final float SMALLEST = 0.55f, SMALLER = 0.7f, LEAST = 82;
    /** Metres from the own car up to which a word says what it is. */
    private static final float NAMED = 1.5f, NAMED_BEFORE = 2;
    /** Free ground between a figure and the line of its lane, and around the own car. */
    private static final float LINE = 5, GAP = 8;
    /** Room for the arrow before an oncoming vehicle. */
    static final float ARROW = 46;
    /** A crowded thing comes nearer to the own car than it is only when it is farther than this, in metres, and only down to this share. */
    private static final float MAY_COME = 1.8f, COMES = 0.6f;
    /** Where a mark without a place in metres is put: right at the car, and far away. Metres from the car. */
    private static final float ROUGH_NEAR = 0.6f, ROUGH_FAR = 10;

    private final AroundThing[] found = new AroundThing[Around.MAX];
    private final AlertLevel[] levels = new AlertLevel[Around.MAX];
    private final AroundThing rough = new AroundThing();
    /** Of the way that is left: how much a figure goes in this drawing, one that stands, and its brightness. */
    private float part, calmPart, fadePart;
    private boolean drives, fades;

    Placed() {
        super(MOST);
        for (int i = 0; i < found.length; i++) found[i] = new AroundThing();
    }

    @Override
    void update(CarState state, Stage s, long now) {
        part = part(now, FOLLOW_MS);
        calmPart = part(now, CALM_MS);
        fadePart = part(now, FADE_MS);
        drives = !state.places.stands(now);
        lastMs = now;
        boolean anew = s != last;
        last = s;
        for (int i = 0; i < count; i++) all[i].seen = false;
        for (int i = 0; i < more.length; i++) more[i] = 0;
        copy(state);
        fades = false;
        boolean arrows = state.places.traffic() != Traffic.UNKNOWN && !drives;
        int n = state.placed() ? state.places.read(now, found) : 0;
        for (int i = 0; i < n; i++) levels[i] = AlertLevel.NONE;
        int kept = count;
        // The marks first: they say how urgent each thing is. What has no place gets a rough one.
        for (int c = 0; c < state.cameras.size(); c++) {
            CarState.Camera camera = state.cameras.get(c);
            Scene scene = scenes[c];
            for (int k = 0; k < scene.count; k++) {
                if (camera.onlyUrgent && scene.levels[k] == AlertLevel.NONE) continue;
                if (scene.kinds[k].group == Kind.Group.SIGN) continue;
                if (camera.measured && marked(n, camera.place, scene.ids[k], scene.levels[k])) continue;
                int at = k * 4;
                if (camera.place == Place.TOP && scene.levels[k] == AlertLevel.NONE && Scene.ownCar(scene.kinds[k], scene.boxes[at],
                        scene.boxes[at + 1], scene.boxes[at + 2], scene.boxes[at + 3])) continue;
                guess(camera.place, scene, k);
                kept = put(kept, camera.id, scene.ids[k], rough, scene.levels[k], s, false);
            }
        }
        for (int i = 0; i < n; i++) kept = put(kept, "", found[i].id, found[i], levels[i], s, arrows);
        dropUnseen(count);
        nearestFirst();
        inwards(s);
        outwards(s);
        moving = fades;
        for (int i = 0; i < count; i++) follow(all[i], s, anew);
        signs(state, s);
    }

    private float part(long now, float slow) {
        return 1 - (float) Math.exp(-Math.max(0, now - lastMs) / slow);
    }

    /** @return whether a thing with a place has this mark; then it gets its level */
    private boolean marked(int n, Place place, int id, AlertLevel level) {
        boolean any = false;
        for (int i = 0; i < n; i++) {
            if (!found[i].marked(place, id)) continue;
            any = true;
            if (level.compareTo(levels[i]) > 0) levels[i] = level;
        }
        return any;
    }

    /** From the box alone: the side is right, and near or far roughly. */
    private void guess(Place place, Scene scene, int k) {
        float l = scene.boxes[k * 4];
        float t = scene.boxes[k * 4 + 1];
        float r = scene.boxes[k * 4 + 2];
        float b = scene.boxes[k * 4 + 3];
        AroundThing o = rough;
        o.kind(scene.kinds[k]);
        float side = Math.max(-1, Math.min(1, l + r - 1));
        float away = ROUGH_NEAR + (1 - near(o.kind, l, t, r, b)) * (ROUGH_FAR - ROUGH_NEAR);
        switch (place) {
            case FRONT: case REAR:
                o.aside = side * (1.2f + 0.8f * away);
                o.y = (place == Place.FRONT ? 1 : -1) * (END + away + o.along / 2);
                break;
            case LEFT: case RIGHT:
                o.aside = (place == Place.LEFT ? -1 : 1) * (SIDE + away * 0.6f + o.wide / 2);
                // The front of the car is at the right edge of the left picture, and at the left edge of the right one.
                o.y = (place == Place.LEFT ? side : -side) * (1.5f + away * 0.5f);
                break;
            default:
                o.aside = side * 5;
                o.y = -(t + b - 1) * 5;
        }
        o.lane = Lane.UNCLEAR;
        o.way = Way.UNKNOWN;
        o.exact = o.across = o.confirmed = false;
        o.state = AroundThing.State.SEEN;
        o.ageMs = 0;
    }

    /** @return how many of the list from before are still at its begin */
    private int put(int kept, String source, int id, AroundThing o, AlertLevel level, Stage s, boolean arrows) {
        Thing t = find(kept, source, id);
        if (t == null) {
            if (count == all.length) kept = dropUnseen(kept);
            // Far away and calm, or the list would be full of nearer ones: only counted.
            if (count == all.length && level == AlertLevel.NONE) {
                more[side(o.aside, o.y).ordinal()]++;
                return kept;
            }
            if (count == all.length) count--;
            t = all[count++];
            t.source = source;
            t.id = id;
            t.named = t.tagged = false;
            t.turn = 0;
            t.x = Float.NaN;
            t.away = Float.NaN;
            t.tone = Float.NaN;
            t.unclearMs = Thing.NEVER;
        }
        t.seen = true;
        t.kind = o.kind;
        t.level = level;
        // A long one without a name looks like a bus, not like a car.
        t.figure = o.kind == Kind.VEHICLE && o.along > LONG ? Figure.BUS : Figure.of(o.kind);
        t.place = side(o.aside, o.y);
        t.lane = lane(o);
        t.soft = !o.exact;
        t.calm = o.calm && level == AlertLevel.NONE;
        boolean oncoming = o.way == Way.ONCOMING && o.confirmed;
        // Behind the car it has passed.
        t.arrow = arrows && oncoming && o.y > 0 && o.state == AroundThing.State.SEEN;
        t.turn = o.across && o.kind.rolls() ? o.heading < 0 ? 270 : 90 : arrows && oncoming ? 180 : 0;
        fade(t, level != AlertLevel.NONE ? 1 : Math.max(Palette.PALEST, tone(t.lane) * o.strength()));
        if (t.lane != Lane.UNCLEAR || o.y <= END || !drives) t.unclearMs = Thing.NEVER;
        else if (t.unclearMs == Thing.NEVER) t.unclearMs = lastMs;
        t.doubt = t.unclearMs != Thing.NEVER && lastMs - t.unclearMs >= DOUBT_MS;
        float gapX = Math.max(0, Math.abs(o.aside) - SIDE - o.wide / 2);
        float gapY = Math.max(0, Math.abs(o.y) - END - o.along / 2);
        float away = (float) Math.sqrt(gapX * gapX + gapY * gapY);
        t.away = away;
        // That there is a car or some vehicle shows its figure. A word at each one in a queue hides what matters.
        t.named = level != AlertLevel.NONE || !o.kind.plain() && o.kind != Kind.CAR && away < (t.named ? NAMED_BEFORE : NAMED);
        size(t, o, s, gapY);
        aim(t, o, s, gapY);
        return kept;
    }

    /** Slowly, but an alert is bright at once. */
    private void fade(Thing t, float to) {
        t.tone = t.level != AlertLevel.NONE || Float.isNaN(t.tone) || Math.abs(to - t.tone) < 0.02f ? to : t.tone + (to - t.tone) * fadePart;
        fades |= t.tone != to;
    }

    /** Before the car it is worse to show something wrongly beside the own lane than to say that it is not sure. */
    private static Lane lane(AroundThing o) {
        return (o.lane == Lane.LEFT || o.lane == Lane.RIGHT) && o.ownPossible && o.y > END ? Lane.UNCLEAR : o.lane;
    }

    private static float tone(Lane lane) {
        switch (lane) {
            case OWN: return 1;
            case LEFT: case RIGHT: return Palette.NEXT_LANE;
            case UNCLEAR: return Palette.UNSURE;
            default: return Palette.ASIDE;
        }
    }

    /** Beside the car, or before or behind it. */
    private static Place side(float aside, float y) {
        if (Math.abs(y) < END + 0.4f) return aside < 0 ? Place.LEFT : Place.RIGHT;
        return y > 0 ? Place.FRONT : Place.REAR;
    }

    /** True to scale when it is near; farther away smaller, as the ground is, but never so small that it is overlooked. */
    private static void size(Thing t, AroundThing o, Stage s, float gapY) {
        t.shift = t.arrow ? -arrow(s) / 2 : 0;
        if (s.little) {
            t.halfW = t.halfH = s.plate / 2 + 6;
            t.scale = 0;
            if (t.arrow) t.halfH += arrow(s) / 2;
            return;
        }
        float w = t.figure.halfWidth;
        float h = t.figure.halfLength;
        float exact = Math.min(o.along / (2 * h), o.wide / (2 * w)) * Press.METRE;
        float pressed = (s.along.units(gapY + o.along) - s.along.units(gapY)) / (o.along * Press.METRE);
        t.scale = Math.max(exact * Math.max(SMALLEST, Math.min(1, pressed)), LEAST * Figure.size(t.kind) / (2 * Math.max(w, h)));
        boolean across = t.turn == 90 || t.turn == 270;
        t.halfW = (across ? h : w) * t.scale + PAD;
        t.halfH = (across ? w : h) * t.scale + PAD;
        if (t.arrow) t.halfH += arrow(s) / 2;
    }

    static float arrow(Stage s) {
        return s.little ? s.plate * 0.4f : ARROW;
    }

    /** Along the road the near end counts, because it is what one must not touch. Aside its middle, which says the lane. */
    private static void aim(Thing t, AroundThing o, Stage s, float gapY) {
        float border = END + o.along / 2;
        float along = Math.abs(o.y);
        float beside = Stage.CAR_END + t.halfH;
        t.toY = along < border ? along / border * beside : beside + s.along.units(gapY);
        t.outward = o.y < 0 ? 1 : -1;
        t.toY *= t.outward;
        // Rows that are nearer than so are not for a thing that is moved because others need room.
        t.nearest = gapY < MAY_COME ? Math.abs(t.toY) : beside + s.along.units(gapY) * COMES;
        float x = s.aside.units(Math.abs(o.aside)) * (o.aside < 0 ? -1 : 1);
        float half = t.halfW - (s.little ? 6 : PAD) + LINE;
        float line = Stage.HALF;
        t.least = s.left + t.halfW + 2;
        t.most = -t.least;
        switch (t.lane) {
            case OWN:
                float free = Math.max(0, line - half);
                t.least = -free;
                t.most = free;
                break;
            case LEFT: t.most = Math.max(t.least, -line - half); break;
            case RIGHT: t.least = Math.min(t.most, line + half); break;
            case FAR_LEFT: t.most = Math.max(t.least, -s.aside.units(5) - LINE); break;
            case FAR_RIGHT: t.least = Math.min(t.most, s.aside.units(5) + LINE); break;
            case ROADSIDE:
                if (o.aside < 0) t.most = Math.max(t.least, -line - half);
                else t.least = Math.min(t.most, line + half);
                break;
            default:
        }
        x = clamp(x, t.least, t.most);
        // Not on the own car: beside it out to the side, else away along the road.
        float overX = Stage.CAR_SIDE + t.halfW + GAP - Math.abs(x);
        float overY = beside - Math.abs(t.toY);
        if (overX > 0 && overY > 0) {
            boolean aside = Math.abs(x) + overX <= t.most || -Math.abs(x) - overX >= t.least;
            if (aside && (t.lane != Lane.OWN || overX < overY)) {
                x += o.aside < 0 ? -overX : overX;
                x = clamp(x, s.left + t.halfW + 2, s.right - t.halfW - 2);
            } else t.toY = t.outward * beside;
        }
        t.toX = x;
        float most = s.bottom - t.halfH - 4;
        t.toY = clamp(t.toY, -most, most);
        t.nearest = Math.min(t.nearest, Math.abs(t.toY));
    }

    private static float clamp(float v, float least, float most) {
        return Math.max(least, Math.min(most, v));
    }

    /** What has a warning first, so that it always has room, then by the distance. The order from before stays in doubt. */
    private void nearestFirst() {
        for (int i = 1; i < count; i++) {
            Thing t = all[i];
            int at = i;
            for (; at > 0 && before(t, all[at - 1]); at--) all[at] = all[at - 1];
            all[at] = t;
        }
    }

    private static boolean before(Thing a, Thing b) {
        boolean urgent = a.level.compareTo(AlertLevel.WARNING) >= 0;
        if (urgent != b.level.compareTo(AlertLevel.WARNING) >= 0) return urgent;
        return a.away < b.away - ORDER;
    }

    /** From the farthest to the nearest: a far thing at the edge moves a nearer, but not a near one, a little towards the car. */
    private void inwards(Stage s) {
        for (int i = count - 2; i >= 0; i--) {
            Thing t = all[i];
            for (int turn = 0; turn < 3; turn++) {
                Thing o = hit(t, t.toX, t.toY, i + 1, count);
                if (o == null || o.outward != t.outward || Math.abs(o.toY) < Math.abs(t.toY)) break;
                float to = Math.abs(o.toY) - o.halfH - t.halfH - 5;
                if (to >= Math.abs(t.toY)) break;
                t.toY = t.outward * Math.max(t.nearest, to);
                if (to < t.nearest) break;
            }
        }
    }

    /** From the nearest on: each one to the next free place in its lane, a little aside or farther away. Without one it is counted. */
    private void outwards(Stage s) {
        int n = 0;
        for (int i = 0; i < count; i++) {
            Thing t = all[i];
            // An alert is never only a number.
            if (!settle(t, n, s) && !(smaller(t, s) && settle(t, n, s)) && t.level == AlertLevel.NONE) {
                more[t.place.ordinal()]++;
                continue;
            }
            all[i] = all[n];
            all[n++] = t;
        }
        count = n;
    }

    /** A far figure can be smaller than usual when it would only be a number else. A near one keeps its size. */
    private static boolean smaller(Thing t, Stage s) {
        float least = LEAST * Figure.size(t.kind) / (2 * Math.max(t.figure.halfWidth, t.figure.halfLength));
        if (s.little || t.away < MAY_COME || t.scale <= least) return false;
        float now = Math.max(least, t.scale * SMALLER);
        float spare = t.arrow ? arrow(s) / 2 : 0;
        t.halfW = (t.halfW - PAD) * now / t.scale + PAD;
        t.halfH = (t.halfH - spare - PAD) * now / t.scale + PAD + spare;
        t.scale = now;
        return true;
    }

    private boolean settle(Thing t, int n, Stage s) {
        float edge = s.bottom - t.halfH - 3;
        float step = Math.max(4, t.halfH / 6);
        float nudge = t.halfW / 4;
        for (float y = Math.abs(t.toY); y <= edge; y += step) {
            for (int k = 0; k < 5; k++) {
                float x = clamp(t.toX + (k + 1) / 2 * (k % 2 == 0 ? nudge : -nudge), Math.min(t.least, t.toX), Math.max(t.most, t.toX));
                if (Math.abs(x) < t.halfW + Stage.CAR_SIDE && y < t.halfH + Stage.CAR_END - 1) continue;
                if (hit(t, x, t.outward * y, 0, n) != null) continue;
                t.toX = x;
                t.toY = t.outward * y;
                return true;
            }
        }
        return false;
    }

    private Thing hit(Thing t, float x, float y, int from, int to) {
        for (int k = from; k < to; k++) {
            Thing o = all[k];
            if (Math.abs(x - o.toX) < t.halfW + o.halfW + 4 && Math.abs(y - o.toY) < t.halfH + o.halfH + 4) return o;
        }
        return null;
    }

    /** Smoothly to its place. The places go on between two looks, so a drawing is needed as long as one of them moves. */
    private void follow(Thing t, Stage s, boolean anew) {
        float x = t.toX;
        float y = t.toY;
        if (!anew && !Float.isNaN(t.x) && Math.hypot(x - t.x, y - t.y) * s.unit >= 1) {
            float on = t.calm ? calmPart : part;
            x = t.x + (x - t.x) * on;
            y = t.y + (y - t.y) * on;
            moving = true;
        }
        t.x = x;
        t.y = y;
    }
}
