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
 * picture that has no place in metres is still drawn at its side, roughly and as a thing whose place is not sure. What is farther
 * away than the drawn road is pressed in to its end; what then has no room is counted, and never just left out. All places stay in
 * metres on the ground here: {@link Eye} turns them into pixels last.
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
    /** How bright a figure is: in the own lane, in the next one, and farther aside; and how much less far away. */
    private static final float OWN = 1, NEXT = 0.93f, ASIDE = 0.86f;
    private static final float FAR_AWAY = 0.1f;
    /** Beside the own lane and farther than the next one, in metres from the own middle. */
    private static final float FAR = 4.6f;
    /** Two figures may lie on each other by so much of their size: a place is never exact to the hand's breadth. */
    private static final float TOUCH = 0.86f;
    /** The same aside. A figure is seen from behind and above, so a gap between two lanes is easy to see. */
    private static final float TOUCH_ASIDE = 0.78f;
    /** A figure with little room is moved so far at most, in metres, and by such a share of its distance. */
    private static final float MOVES = 0.8f, MOVES_MORE = 0.2f;
    /** Nothing is drawn farther aside, in metres. */
    private static final float WIDEST = 6.3f;
    /** No vehicle is drawn longer, in metres: the rest is not on the drawing in any case. */
    private static final float LONGEST = 14;
    /** So little nobody sees, in metres; and a second. */
    private static final float NOTHING = 0.03f, STILL = 0.06f;
    /** Room between the own car and a thing, in metres. */
    private static final float GAP = 0.05f;
    /** So slowly the end of a long vehicle comes when it was seen at last, and a sign moves over its place. */
    private static final float OPENS_MS = 500, LEANS_MS = 150;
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
    private float part, calmPart, fadePart, leanPart;
    /** Since the last drawing, in seconds. */
    private float glideS;
    private boolean drives, fades;
    /** Only while {@link #update} runs. */
    private CarState lastState;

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
        leanPart = part(now, LEANS_MS);
        lastMs = now;
        lastState = state;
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
        signs(state);
        light.update(state, urgent(state.level()), now);
        moving |= light.moving | Posts.place(all, count, s, light, anew ? 1 : leanPart);
    }

    /** What the alert is about, or null when that has no place. */
    private Thing urgent(AlertLevel level) {
        if (level.compareTo(AlertLevel.WARNING) >= 0) for (int i = 0; i < count; i++) if (all[i].level == level) return all[i];
        return null;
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
            t.up = Float.NaN;
            t.openFront = o.openFront;
            t.openRear = o.openRear;
            t.closed = 1;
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
        t.lost = t.carried && !lastState.side(side).watch.watched();
        t.strength = o.strength() * there;
        t.there = there;
        t.soft = !o.exact && !t.carried;
        t.calm = o.calm && level == AlertLevel.NONE;
        // While the own car drives, who comes towards us is wrong more often than right, so nobody is told so.
        boolean oncoming = o.way == Way.ONCOMING && o.kind.rolls();
        t.turn = o.across && o.kind.rolls() ? o.heading < 0 ? 270 : 90 : ways && oncoming && o.confirmed && !drives ? 180 : 0;
        t.form = Form.of(o.kind, o.along);
        fade(t, level != AlertLevel.NONE ? 1 : tone(t.lane) * (t.carried ? 1 : o.strength()) * (1 - FAR_AWAY * Figures.far(o.aside, o.y, o.wide, o.along)));
        if (t.lane != Lane.UNCLEAR || o.y <= END || !drives) t.unclearMs = Thing.NEVER;
        else if (t.unclearMs == Thing.NEVER) t.unclearMs = lastMs;
        t.doubt = t.unclearMs != Thing.NEVER && lastMs - t.unclearMs >= DOUBT_MS;
        boolean fresh = Float.isNaN(t.patchPart);
        t.patchPart = fresh || seats == null ? t.soft || t.doubt ? 1 : 0 : slowly(t.patchPart, t.soft || t.doubt ? 1 : 0);
        t.softPart = fresh || seats == null ? t.soft ? 1 : 0 : slowly(t.softPart, t.soft ? 1 : 0);
        float gapX = Math.max(0, Math.abs(o.aside) - SIDE - o.wide / 2);
        float gapY = Math.max(0, Math.abs(o.y) - END - o.along / 2);
        t.away = (float) Math.sqrt(gapX * gapX + gapY * gapY);
        size(t, o);
        open(t, o);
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

    /** The ground that the figure takes, true to scale. */
    private void size(Thing t, AroundThing o) {
        t.wide = o.wide;
        t.along = Math.min(o.along, LONGEST);
        boolean across = t.turn == 90 || t.turn == 270;
        t.halfW = (across ? t.along : t.wide) / 2;
        t.halfL = (across ? t.wide : t.along) / 2;
        float aside = t.halfW + Math.max(clamp(o.errorAside, ROUGH_LEAST, ROUGH_MOST), t.doubt ? BOTH_LANES : 0);
        float along = t.halfL + clamp(o.errorAlong, ROUGH_LEAST, ROUGH_MOST);
        // One that grows with a jump would look like news.
        t.patchX = grown(t.patched ? t.patchX : aside, aside);
        t.patchY = grown(t.patched ? t.patchY : along, along);
        t.patched = t.soft || t.doubt;
    }

    /** An end that is seen at last does not appear from one moment to the next. */
    private void open(Thing t, AroundThing o) {
        if (o.openFront != t.openFront || o.openRear != t.openRear) {
            t.wasFront = t.openFront;
            t.wasRear = t.openRear;
            t.openFront = o.openFront;
            t.openRear = o.openRear;
            t.closed = 0;
        }
        if (t.closed == 1) return;
        t.closed = Math.min(1, t.closed + glideS * 1000 / OPENS_MS);
        fades = true;
    }

    private float grown(float from, float to) {
        if (Math.abs(to - from) < NOTHING) return to;
        fades = true;
        return from + (to - from) * fadePart;
    }

    /** Along the road the near end counts, because it is what one must not touch. Aside its middle, which says the lane. */
    private static void aim(Thing t, AroundThing o, Stage s, float gapY) {
        t.outward = o.y < 0 ? -1 : 1;
        float beside = END + t.halfL;
        float border = END + o.along / 2;
        float along = Math.abs(o.y);
        float y = along < border ? along / border * beside : beside + (o.y < 0 ? s.behind : s.ahead).place(gapY);
        float x = s.aside.place(Math.abs(o.aside)) * (o.aside < 0 ? -1 : 1);
        float line = Stage.LANE;
        // A little over the line is still beside it, and who is narrow rides on the line in a queue.
        float half = t.form == Form.TWO || t.form.sign() ? 0 : t.halfW * TOUCH_ASIDE;
        t.most = WIDEST;
        t.least = -t.most;
        switch (t.lane) {
            case OWN:
                t.most = Math.max(0, line - t.halfW * TOUCH_ASIDE);
                t.least = -t.most;
                break;
            case LEFT: t.most = -line - half; break;
            case RIGHT: t.least = line + half; break;
            case FAR_LEFT: t.most = -Math.max(FAR, line + half); break;
            case FAR_RIGHT: t.least = Math.max(FAR, line + half); break;
            case ROADSIDE:
                if (o.aside < 0) t.most = -line - half;
                else t.least = line + half;
                break;
            default:
        }
        x = clamp(x, t.least, t.most);
        // Not on the own car: beside it out to the side, else away along the road.
        float overX = Stage.CAR_WIDE + t.halfW + GAP - Math.abs(x);
        float overY = beside + GAP - y;
        if (overX > 0 && overY > 0) {
            boolean aside = Math.abs(x) + overX <= (o.aside < 0 ? -t.least : t.most);
            if (aside && (t.lane != Lane.OWN || overX < overY)) x += o.aside < 0 ? -overX : overX;
            else y = beside + GAP;
        }
        // What stands right behind the car would hide its rear, because it is high and seen from behind.
        if (t.outward < 0 && !t.form.sign() && Math.abs(x) < Stage.CAR_WIDE + t.halfW) y = Math.max(y, beside + t.form.high);
        t.toY = t.outward * y;
        // Enough of it stays on the surface, and none of it behind the words.
        float room = Math.min(t.halfW, 0.5f);
        float near = clamp(t.toY - t.halfL, s.leastY, s.most);
        float left = s.left(near) + room;
        float right = s.right(near) - room;
        // On a narrow surface the far lane is not to be seen, so what is there stands at the edge.
        if (t.lane == Lane.FAR_LEFT) t.most = Math.min(-line - half, Math.max(t.most, left));
        if (t.lane == Lane.FAR_RIGHT) t.least = Math.max(line + half, Math.min(t.least, right));
        t.toX = clamp(x, Math.min(left, t.most), Math.max(right, t.least));
        t.most = Math.min(t.most, Math.max(right, t.toX));
        t.least = Math.max(t.least, Math.min(left, t.toX));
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
            boolean room = settle(t, n, s, true) || settle(t, n, s, false);
            // Who has no body of metal around him is drawn in front of all others, so he stays where he is.
            if (!room && t.kind.vulnerable) room = true;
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

    /** @param small also apart from who has no body of metal: better so, but he is drawn in front in any case */
    private boolean settle(Thing t, int n, Stage s, boolean small) {
        float most = MOVES + MOVES_MORE * t.away;
        for (float on = 0; on <= most; on += 0.2f) {
            float y = t.toY + t.outward * on;
            if (on > 0 && gone(t, y, s)) return false;
            for (int k = 0; k < 5; k++) {
                // First away from us, and never into a lane where it is not.
                float aside = (k + 1) / 2 * 0.25f * (k % 2 == 0 == t.toX >= 0 ? -1 : 1);
                float x = clamp(t.toX + aside, Math.min(t.least, t.toX), Math.max(t.most, t.toX));
                if (Math.abs(x) < t.halfW + Stage.CAR_WIDE && Math.abs(y) < t.halfL + END || hit(t, x, y, n, small)) continue;
                t.toX = x;
                t.toY = y;
                return true;
            }
        }
        return false;
    }

    /** Farther out too little of it would be seen. */
    private static boolean gone(Thing t, float y, Stage s) {
        return y > 0 ? y - t.halfL > s.most + NOTHING : y + t.halfL < s.leastY - NOTHING;
    }

    private boolean hit(Thing t, float x, float y, int to, boolean small) {
        for (int k = 0; k < to; k++) {
            Thing o = all[k];
            if (!small && o.kind.vulnerable) continue;
            if (Math.abs(x - o.toX) < (t.halfW + o.halfW) * TOUCH_ASIDE && Math.abs(y - o.toY) < (t.halfL + o.halfL) * TOUCH) return true;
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
        if (!anew && !Float.isNaN(t.x) && Math.hypot(x - t.x, y - t.y) >= NOTHING) {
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
            // The way of the seat is never more than that on the drawing, because far away is pressed together.
            t.offX -= beyond(t.toX - t.wasX, t.nowX - t.seatX);
            t.offY -= beyond(t.toY - t.wasY, t.nowY - t.seatY);
            float pull = t.level.compareTo(AlertLevel.WARNING) >= 0 ? GLIDE_ALERT : GLIDE;
            for (float left = Math.min(0.5f, glideS); left > 0; left -= 0.02f) {
                float d = Math.min(0.02f, left);
                t.offVx -= (pull * pull * t.offX + 2 * pull * t.offVx) * d;
                t.offVy -= (pull * pull * t.offY + 2 * pull * t.offVy) * d;
                t.offX += t.offVx * d;
                t.offY += t.offVy * d;
            }
            if (Math.abs(t.offX) + Math.abs(t.offY) < NOTHING && Math.abs(t.offVx) + Math.abs(t.offVy) < STILL) t.offX = t.offY = t.offVx = t.offVy = 0;
            else moving = true;
            around(t);
        }
        t.wasX = t.toX;
        t.wasY = t.toY;
        t.seatX = t.nowX;
        t.seatY = t.nowY;
        t.x = t.toX + t.offX;
        t.y = t.toY + t.offY;
    }

    /** On its way a figure goes around the own car, never over it: until it is past the corner it stays on the side where it was. */
    private static void around(Thing t) {
        float w = Stage.CAR_WIDE + t.halfW;
        float l = END + t.halfL;
        if (Math.abs(t.toX + t.offX) >= w || Math.abs(t.toY + t.offY) >= l) return;
        boolean beside = w - Math.abs(t.x) < l - Math.abs(t.y);
        // To the other side of the car there is no such way.
        if (beside ? Math.abs(t.toY) < l && t.toX * t.x <= 0 : Math.abs(t.toX) < w && t.toY * t.y <= 0) return;
        if (beside) {
            t.offX = Math.copySign(w, t.x) - t.toX;
            t.offVx = 0;
        } else {
            t.offY = Math.copySign(l, t.y) - t.toY;
            t.offVy = 0;
        }
    }

    /** The part of a step that its seat does not explain. */
    private static float beyond(float step, float seat) {
        float least = Math.min(0, seat);
        float most = Math.max(0, seat);
        return step < least ? step - least : step > most ? step - most : 0;
    }
}
