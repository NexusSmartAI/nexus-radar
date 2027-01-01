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
 * One figure for each thing, however many cameras see it, true to scale at its place in metres and in its lane. A mark of a
 * picture that has no place in metres is still drawn at its side, roughly and as a thing whose place is not sure. What is outside
 * of the ring is pressed in to its edge; what then has no room is counted, and never just left out.
 *
 * <p>Boxes are shares of the picture as the driver has confirmed it: upright, and left and right as seen from his seat when
 * he looks out to that side. Then the right edge of the picture is
 * <ul><li>FRONT: the right side of the car,
 * <li>REAR: also the right side, as in every mirror and reversing picture,
 * <li>LEFT: the front, because the camera looks to the left,
 * <li>RIGHT: the rear, because it looks to the right,
 * <li>TOP: the right side; the front is at the upper edge.</ul>
 */
final class Placed extends Things {
    private static final int MOST = 24;
    /** The car ends here, in metres from its middle. */
    private static final float END = Stage.CAR_LONG, SIDE = 0.85f;
    /** Two things change their order in the list only when the difference is bigger, in metres. */
    private static final float ORDER = 0.5f;
    /** So slowly a figure follows its thing. One that stands only seems to move, because the next look puts it a little elsewhere. */
    private static final float FOLLOW_MS = 120, CALM_MS = 700;
    /** How fast an offset gets less, per second: usually, and with an alert. */
    private static final float GLIDE = 5, GLIDE_ALERT = 14;
    /** So slowly it gets brighter or paler: a jam of figures that blink says nothing. */
    private static final float FADE_MS = 500;
    /** An unclear lane is worth to be shown after so long, and only while the car drives: in a queue it helps nobody. */
    private static final long DOUBT_MS = 1000;
    /** Longer than any car, in metres. */
    private static final float LONG = 6;
    /** How bright a figure is: in the own lane, in the next one, farther aside, and all others during an alert. */
    private static final float OWN = 0.9f, NEXT = 0.76f, ASIDE = 0.62f, OTHERS = 0.72f;
    /** Beside the own lane and farther than the next one, in metres from the own middle. */
    private static final float FAR = 4.6f;
    /** Two figures may lie on each other by so much of their size: a place is never exact to the hand's breadth. */
    private static final float TOUCH = 0.86f;
    /** The same aside, where the figures have mirrors or a handlebar. */
    private static final float TOUCH_ASIDE = 0.78f;
    /** A figure with little room is moved so far at most, in metres, and by such a share of its distance. */
    private static final float MOVES = 0.8f, MOVES_MORE = 0.2f;
    /**
     * Around a thing at a rough place, in metres: its usual error, but at least and at most so much. From the box in a picture alone;
     * and over the next lane too.
     */
    private static final float ROUGH_LEAST = 0.7f, ROUGH_MOST = 3, GUESS = 1.2f, BOTH_LANES = 1.6f;
    /** Where a mark without a place in metres is put: right at the car, and far away. Metres from the car. */
    private static final float ROUGH_NEAR = 0.6f, ROUGH_FAR = 8;

    private final AroundThing[] found = new AroundThing[Around.MAX];
    private final AlertLevel[] levels = new AlertLevel[Around.MAX];
    private final AroundThing rough = new AroundThing();
    /** Of the way that is left: how much a figure goes in this drawing, one that stands, and its brightness. */
    private float part, calmPart, fadePart;
    /** Since the last drawing, in seconds. */
    private float glideS;
    private boolean drives, fades, alarm;

    /** Calms the places, or null: then each is drawn where it is known to be. */
    private final Seats seats;

    Placed() {
        this(null);
    }

    Placed(Seats seats) {
        super(MOST);
        this.seats = seats;
        for (int i = 0; i < found.length; i++) found[i] = new AroundThing();
    }

    /** @param now on the clock of the places */
    void update(CarState state, Stage s, long now) {
        part = part(now, FOLLOW_MS);
        calmPart = part(now, CALM_MS);
        fadePart = part(now, FADE_MS);
        glideS = Math.max(0, now - lastMs) / 1000f;
        drives = state.places != null && !state.places.stands(now);
        alarm = state.level().compareTo(AlertLevel.WARNING) >= 0;
        lastMs = now;
        // Another size or scale has other places, and it is there at once.
        boolean anew = s != last;
        last = s;
        for (int i = 0; i < count; i++) all[i].seen = false;
        for (int i = 0; i < more.length; i++) more[i] = 0;
        copy(state);
        fades = false;
        boolean ways = state.places != null && state.places.traffic() != Traffic.UNKNOWN;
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
                // Nearly all of these get a place with the next look, so without an alert they would only blink.
                if (seats != null && camera.measured && scene.levels[k] == AlertLevel.NONE) continue;
                guess(camera.place, scene, k);
                kept = put(kept, camera.id, scene.ids[k], rough, scene.levels[k], s, false, camera.place, 1);
            }
        }
        if (seats == null) {
            for (int i = 0; i < n; i++) kept = put(kept, "", found[i].id, found[i], levels[i], s, ways, null, 1);
        } else {
            seats.update(found, levels, n, s.scale == Stage.Scale.BACK, now);
            for (int i = 0; i < seats.count(); i++) {
                AroundThing t = seats.thing(i);
                kept = put(kept, "", t.id, t, seats.level(i), s, ways, null, seats.part(i));
            }
        }
        dropUnseen(count);
        nearestFirst();
        settle(s);
        moving = fades || seats != null && seats.moving;
        for (int i = 0; i < count; i++) follow(all[i], anew);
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
        o.errorAside = o.errorAlong = GUESS;
        o.speed = Float.NaN;
        o.state = AroundThing.State.SEEN;
        o.ageMs = 0;
    }

    /**
     * @param there 0 to 1, while it comes or goes
     * @param place of the camera whose mark this is, null for a thing with a place in metres
     * @return how many of the list from before are still at its begin
     */
    private int put(int kept, String source, int id, AroundThing o, AlertLevel level, Stage s, boolean ways, Place place, float there) {
        Thing t = find(kept, source, id);
        Place side = place == null || place == Place.TOP ? side(o.aside, o.y) : place;
        if (t == null) {
            if (count == all.length) kept = dropUnseen(kept);
            // Far away and calm, or the list would be full of nearer ones: only counted.
            if (count == all.length && level == AlertLevel.NONE) {
                more[side.ordinal()]++;
                return kept;
            }
            if (count == all.length) more[all[--count].place.ordinal()]++;
            t = all[count++];
            t.source = source;
            t.id = id;
            t.x = Float.NaN;
            t.tone = Float.NaN;
            t.unclearMs = Thing.NEVER;
            t.patched = false;
            t.patchPart = Float.NaN;
            t.offX = t.offY = t.offVx = t.offVy = 0;
        }
        t.seen = true;
        t.nowX = o.aside;
        t.nowY = o.y;
        t.kind = o.kind;
        t.level = level;
        t.place = side;
        // A long van can be a small bus: only its length is known then.
        t.lane = lane(o);
        t.carried = o.state == AroundThing.State.CARRIED && level == AlertLevel.NONE;
        t.strength = o.strength() * there;
        t.there = there;
        t.soft = !o.exact && !t.carried;
        t.calm = o.calm && level == AlertLevel.NONE;
        // While the own car drives, who comes towards us is wrong more often than right, so nobody is told so.
        boolean oncoming = o.way == Way.ONCOMING && o.kind.rolls();
        t.turn = o.across && o.kind.rolls() ? o.heading < 0 ? 270 : 90 : ways && oncoming && o.confirmed && !drives ? 180 : 0;
        // Nor may it seem to drive our way: the plain form has no front.
        boolean plain = oncoming && t.turn == 0 || o.kind == Kind.VAN && o.along > LONG;
        t.figure = Figure.of(plain ? Kind.VEHICLE : o.kind, o.along);
        boolean known = o.confirmed && (t.turn != 0 || ways && o.way == Way.SAME);
        t.speed = known && !o.calm && o.exact && !t.carried && o.kind.rolls() && o.speed > 0 ? o.speed : 0;
        t.hides = o.exact && !t.carried && (o.along > LONG && o.kind.group == Kind.Group.VEHICLE || o.kind == Kind.VAN
                || o.kind == Kind.BUS || o.kind == Kind.TRUCK);
        fade(t, level != AlertLevel.NONE ? 1 : tone(t.lane) * (t.carried ? 1 : o.strength()) * (alarm ? OTHERS : 1));
        if (t.lane != Lane.UNCLEAR || o.y <= END || !drives) t.unclearMs = Thing.NEVER;
        else if (t.unclearMs == Thing.NEVER) t.unclearMs = lastMs;
        t.doubt = t.unclearMs != Thing.NEVER && lastMs - t.unclearMs >= DOUBT_MS;
        boolean fresh = Float.isNaN(t.patchPart);
        t.patchPart = fresh || seats == null ? t.soft || t.doubt ? 1 : 0 : slowly(t.patchPart, t.soft || t.doubt ? 1 : 0);
        t.softPart = fresh || seats == null ? t.soft ? 1 : 0 : slowly(t.softPart, t.soft ? 1 : 0);
        float gapX = Math.max(0, Math.abs(o.aside) - SIDE - o.wide / 2);
        float gapY = Math.max(0, Math.abs(o.y) - END - o.along / 2);
        t.away = (float) Math.sqrt(gapX * gapX + gapY * gapY);
        size(t, o, s);
        aim(t, o, s, gapY);
        return kept;
    }

    /** Slowly, but an alert is bright at once. */
    private void fade(Thing t, float to) {
        t.tone = t.level != AlertLevel.NONE || Float.isNaN(t.tone) || Math.abs(to - t.tone) < 0.02f ? to : t.tone + (to - t.tone) * fadePart;
        fades |= t.tone != to;
    }

    private float slowly(float from, float to) {
        if (Math.abs(to - from) < 0.03f) return to;
        fades = true;
        return from + (to - from) * fadePart;
    }

    /** Before the car it is worse to show something wrongly beside the own lane than to say that it is not sure. */
    private static Lane lane(AroundThing o) {
        return (o.lane == Lane.LEFT || o.lane == Lane.RIGHT) && o.ownPossible && o.y > END ? Lane.UNCLEAR : o.lane;
    }

    /** Unsure is as bright as the next lane, because a thing often changes between both. */
    private static float tone(Lane lane) {
        switch (lane) {
            case OWN: return OWN;
            case LEFT: case RIGHT: case UNCLEAR: return NEXT;
            default: return ASIDE;
        }
    }

    /** Beside the car, or before or behind it. */
    private static Place side(float aside, float y) {
        if (Math.abs(y) < END + 0.4f) return aside < 0 ? Place.LEFT : Place.RIGHT;
        return y > 0 ? Place.FRONT : Place.REAR;
    }

    /** The ground that the figure takes, always true to scale. */
    private void size(Thing t, AroundThing o, Stage s) {
        float scale = t.figure.scale(s.metre, Figure.Look.of(t.level));
        float w = t.figure.halfWidth * scale;
        float h = t.figure.halfLength * scale;
        boolean across = t.turn == 90 || t.turn == 270;
        t.halfW = across ? h : w;
        t.down = across ? w : h;
        // Who stands upright reaches up from his place; his head may cover what is behind him.
        t.up = t.figure.upright() ? -0.6f * t.figure.outline.bounds()[1] * scale : t.down;
        float aside = t.halfW + Math.max(clamp(o.errorAside, ROUGH_LEAST, ROUGH_MOST), t.doubt ? BOTH_LANES : 0) * s.metre;
        float along = t.down + clamp(o.errorAlong, ROUGH_LEAST, ROUGH_MOST) * s.metre;
        // One that grows with a jump would look like news.
        boolean slow = t.patched && s == t.patchStage;
        t.patchX = grown(slow ? t.patchX : aside, aside);
        t.patchY = grown(slow ? t.patchY : along, along);
        t.patched = t.soft || t.doubt;
        t.patchStage = s;
    }

    private float grown(float from, float to) {
        if (Math.abs(to - from) < 1) return to;
        fades = true;
        return from + (to - from) * fadePart;
    }

    /**
     * Along the road the near end counts, because it is what one must not touch. Aside its middle, which says the lane. Who stands
     * upright has his feet at his place, however tall his figure is.
     */
    private static void aim(Thing t, AroundThing o, Stage s, float gapY) {
        t.outward = o.y < 0 ? 1 : -1;
        float near = t.figure.upright() ? o.along / 2 * s.metre : o.y < 0 ? t.up : t.down;
        float beside = END * s.metre + near;
        float border = END + o.along / 2;
        float along = Math.abs(o.y);
        float y = along < border ? along / border * beside : beside + (o.y < 0 ? s.behind : s.ahead).pixels(gapY);
        float x = s.aside.pixels(Math.abs(o.aside)) * (o.aside < 0 ? -1 : 1);
        float line = s.scale.lane * s.metre;
        // A little over the line is still beside it, and who is narrow rides on the line in a queue.
        float half = t.figure.narrow() ? 0 : t.halfW * TOUCH_ASIDE;
        t.most = s.ringRx;
        t.least = -t.most;
        switch (t.lane) {
            case OWN:
                t.most = Math.max(0, line - t.halfW * TOUCH_ASIDE);
                t.least = -t.most;
                break;
            case LEFT: t.most = -line - half; break;
            case RIGHT: t.least = line + half; break;
            case FAR_LEFT: t.most = -Math.max(FAR * s.metre, line + half); break;
            case FAR_RIGHT: t.least = Math.max(FAR * s.metre, line + half); break;
            case ROADSIDE:
                if (o.aside < 0) t.most = -line - half;
                else t.least = line + half;
                break;
            default:
        }
        x = clamp(x, t.least, t.most);
        // Not on the own car: beside it out to the side, else away along the road.
        float overX = Stage.CAR_WIDE * s.metre + t.halfW + 1 - Math.abs(x);
        float overY = beside + 1 - y;
        if (overX > 0 && overY > 0) {
            boolean aside = Math.abs(x) + overX <= (o.aside < 0 ? -t.least : t.most);
            if (aside && (t.lane != Lane.OWN || overX < overY)) x += o.aside < 0 ? -overX : overX;
            else y = beside + 1;
        }
        // Into the ring with what is nearest to us: its near end along the road, or its middle beside the car.
        float edge = s.y + t.outward * (along < border ? y : y - near + Math.min(near, 0.9f * s.metre));
        float out = (float) Math.hypot((s.x + x - s.ringX) / s.ringRx, (edge - s.ringY) / s.ringRy);
        if (out > 1) y = Math.max(Math.min(y, beside + 1), y - Math.abs(edge - s.ringY) * (1 - 1 / out));
        // On a small surface so far that enough of it can be seen, as long as it stands before or behind the car.
        if (y > beside + 1) {
            float room = (o.y < 0 ? s.bottom - s.y + t.up : s.y + t.down) - seen(t, s) - 1;
            y = Math.max(beside + 1, Math.min(y, room));
        }
        t.toX = s.x + x;
        t.toY = s.y + t.outward * y;
        t.least += s.x;
        t.most += s.x;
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

    /** From the nearest on: each one to the next room in its lane, a little aside or farther away. Without one it is counted. */
    private void settle(Stage s) {
        int n = 0;
        for (int i = 0; i < count; i++) {
            Thing t = all[i];
            // An alert is never only a number.
            boolean room = settle(t, n, s);
            // It is never gone from one drawing to the next.
            if (!room && seats != null && t.source.isEmpty()) {
                if (t.level == AlertLevel.NONE) seats.crowded(t.id, lastMs);
            } else if (!room && t.level == AlertLevel.NONE) {
                more[t.place.ordinal()]++;
                continue;
            }
            all[i] = all[n];
            all[n++] = t;
        }
        count = n;
    }

    private boolean settle(Thing t, int n, Stage s) {
        float step = 0.2f * s.metre;
        float most = (MOVES + MOVES_MORE * t.away) * s.metre;
        float nudge = 0.25f * s.metre;
        for (float on = 0; on <= most; on += step) {
            float y = t.toY + t.outward * on;
            if (gone(t, y, s)) return false;
            for (int k = 0; k < 5; k++) {
                float x = clamp(t.toX + (k + 1) / 2 * (k % 2 == 0 ? nudge : -nudge), Math.min(t.least, t.toX), Math.max(t.most, t.toX));
                // Behind the car the head of a person may stand before it, but not his feet.
                float top = t.figure.upright() ? 0 : t.up;
                if (Math.abs(x - s.x) < t.halfW + Stage.CAR_WIDE * s.metre && y - top < s.y + END * s.metre && y + t.down > s.y - END * s.metre
                        || hit(t, x, y, n)) continue;
                t.toX = x;
                t.toY = y;
                return true;
            }
        }
        return false;
    }

    /** Farther out too little of it would be seen. */
    private static boolean gone(Thing t, float y, Stage s) {
        return t.outward > 0 ? y - t.up + seen(t, s) > s.bottom : y + t.down - seen(t, s) < 0;
    }

    private static float seen(Thing t, Stage s) {
        return Math.min(t.up + t.down, 0.8f * s.metre) - 1;
    }

    private boolean hit(Thing t, float x, float y, int to) {
        for (int k = 0; k < to; k++) {
            Thing o = all[k];
            if (Math.abs(x - o.toX) < (t.halfW + o.halfW) * TOUCH_ASIDE && y - t.up * TOUCH < o.toY + o.down * TOUCH
                    && y + t.down * TOUCH > o.toY - o.up * TOUCH) return true;
        }
        return false;
    }

    /** Smoothly to its place. The places go on between two looks, so a drawing is needed as long as one of them moves. */
    private void follow(Thing t, boolean anew) {
        float x = t.toX;
        float y = t.toY;
        if (seats != null && t.source.isEmpty()) {
            glide(t, anew || Float.isNaN(t.x));
            return;
        }
        if (!anew && !Float.isNaN(t.x) && Math.hypot(x - t.x, y - t.y) >= 1) {
            float on = t.calm ? calmPart : part;
            x = t.x + (x - t.x) * on;
            y = t.y + (y - t.y) * on;
            moving = true;
        }
        t.x = x;
        t.y = y;
    }

    /**
     * Its seat moves calmly, but the lane, the own car and the other figures can put it elsewhere from one moment to the next. What
     * the seat does not explain is only an offset, and that gets less smoothly.
     */
    private void glide(Thing t, boolean anew) {
        if (anew) {
            t.offX = t.offY = t.offVx = t.offVy = 0;
        } else {
            float metre = last.metre;
            // The way of the seat is never more than that on the drawing, because far away is pressed together.
            t.offX -= beyond(t.toX - t.wasX, (t.nowX - t.seatX) * metre);
            t.offY -= beyond(t.toY - t.wasY, (t.seatY - t.nowY) * metre);
            float pull = t.level.compareTo(AlertLevel.WARNING) >= 0 ? GLIDE_ALERT : GLIDE;
            for (float left = Math.min(0.5f, glideS); left > 0; left -= 0.02f) {
                float d = Math.min(0.02f, left);
                t.offVx -= (pull * pull * t.offX + 2 * pull * t.offVx) * d;
                t.offVy -= (pull * pull * t.offY + 2 * pull * t.offVy) * d;
                t.offX += t.offVx * d;
                t.offY += t.offVy * d;
            }
            if (Math.abs(t.offX) + Math.abs(t.offY) < 0.5f && Math.abs(t.offVx) + Math.abs(t.offVy) < 2) t.offX = t.offY = t.offVx = t.offVy = 0;
            else moving = true;
        }
        t.wasX = t.toX;
        t.wasY = t.toY;
        t.seatX = t.nowX;
        t.seatY = t.nowY;
        t.x = t.toX + t.offX;
        t.y = t.toY + t.offY;
    }

    /** The part of a step that its seat does not explain. */
    private static float beyond(float step, float seat) {
        float least = Math.min(0, seat);
        float most = Math.max(0, seat);
        return step < least ? step - least : step > most ? step - most : 0;
    }
}
