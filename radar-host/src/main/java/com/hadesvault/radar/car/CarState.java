/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.Watch;
import com.hadesvault.radar.Watched;
import com.hadesvault.radar.core.Outage;
import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.around.Places;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.feature.Thresholds;
import com.hadesvault.radar.core.source.Place;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What the car from above shows at one moment: how each side is watched, and what there is to say. Does not change, except
 * for the scenes, which are safe to copy. It never says that a side is clear. No Android classes.
 */
public final class CarState {
    /** One chosen view of the surroundings. */
    static final class Camera {
        final String id;
        final Place place;
        final boolean live;
        final Watch watch;
        /** Null when nothing is recognised now, for whatever reason. */
        final Scene scene;
        /** Its marks are too old, except for that of an alert that is still told. */
        final boolean onlyUrgent;
        final AlertLevel level;
        /** Something moved in its picture, and nobody knows what. */
        final boolean moved;
        /** What it sees has a place in metres. */
        final boolean measured;
        /** When the last look at it gave an answer, on the clock of the places; 0 for never. */
        final long answeredMs;

        Camera(String id, Place place, boolean live, Watch watch, Scene scene, AlertLevel level, boolean moved) {
            this(id, place, live, watch, scene, false, level, moved);
        }

        Camera(String id, Place place, boolean live, Watch watch, Scene scene, boolean onlyUrgent, AlertLevel level, boolean moved) {
            this(id, place, live, watch, scene, onlyUrgent, level, moved, false);
        }

        Camera(String id, Place place, boolean live, Watch watch, Scene scene, boolean onlyUrgent, AlertLevel level, boolean moved,
                boolean measured) {
            this(id, place, live, watch, scene, onlyUrgent, level, moved, measured, 0);
        }

        Camera(String id, Place place, boolean live, Watch watch, Scene scene, boolean onlyUrgent, AlertLevel level, boolean moved,
                boolean measured, long answeredMs) {
            this.measured = measured;
            this.answeredMs = answeredMs;
            this.id = id;
            this.place = place;
            this.live = live;
            this.watch = watch;
            this.scene = live ? scene : null;
            this.onlyUrgent = onlyUrgent;
            this.level = level;
            this.moved = live && moved;
        }

        private boolean urgent() {
            if (!onlyUrgent || scene == null) return false;
            for (int i = 0; i < scene.count; i++) if (scene.levels[i] != AlertLevel.NONE) return true;
            return false;
        }
    }

    /** The lines of text. All can be empty. */
    public static final class Say {
        public static final Say NOTHING = new Say(AlertLevel.NONE, "", "", "", "");
        final AlertLevel level;
        final String alert;
        final String alertBrief;
        /** What to say when there is no picture at all, and what helps then. */
        final String message;
        final String hint;
        /** The parts of the alert: how urgent it is, the thing, and the side; the last one can be empty. */
        final String word, what, side;

        boolean same(Say o) {
            return level == o.level && alert.equals(o.alert) && alertBrief.equals(o.alertBrief)
                    && message.equals(o.message) && hint.equals(o.hint);
        }

        public Say(AlertLevel level, String alert, String alertBrief, String message, String hint) {
            this(level, alert, alertBrief, message, hint, word(alert, alertBrief), what(alertBrief), side(alertBrief));
        }

        /** "Careful: Person, rear" has these three parts. Who knows them better says so. */
        private static String word(String alert, String brief) {
            return alert.endsWith(brief) ? alert.substring(0, alert.length() - brief.length()).replaceAll("[\\s:]+$", "") : "";
        }

        private static String what(String brief) {
            int at = brief.lastIndexOf(", ");
            return at < 0 ? brief : brief.substring(0, at);
        }

        private static String side(String brief) {
            int at = brief.lastIndexOf(", ");
            return at < 0 ? "" : brief.substring(at + 2);
        }

        public Say(AlertLevel level, String alert, String alertBrief, String message, String hint, String word, String what, String side) {
            this.level = level;
            this.alert = alert;
            this.alertBrief = alertBrief;
            this.message = message;
            this.hint = hint;
            this.word = word;
            this.what = what;
            this.side = side;
        }
    }

    static final class Side {
        final Watch watch;
        final AlertLevel level;
        final boolean moved;
        /** Any camera of its own. */
        final boolean camera;
        /** Not watched, but the thing of an alert that is still told stands there. Its figure needs the place of the words. */
        final boolean urgent;
        /** When the last look at it gave an answer, of two cameras the older one; 0 for never. See {@link Ring}. */
        final long answeredMs;

        Side(Watch watch, AlertLevel level, boolean moved, boolean camera, boolean urgent, long answeredMs) {
            this.answeredMs = answeredMs;
            this.watch = watch;
            this.level = level;
            this.moved = moved;
            this.camera = camera;
            this.urgent = urgent;
        }

        /** Without the time of the answer, or the ground would be drawn again at each look. */
        boolean same(Side o) {
            return watch == o.watch && level == o.level && moved == o.moved && camera == o.camera && urgent == o.urgent;
        }
    }

    /** How the own car moves, as far as the drawing needs it. */
    static final class Drive {
        static final long NO_LINES = Long.MIN_VALUE;
        static final Drive UNKNOWN = new Drive(false, Float.NaN, NO_LINES);
        final boolean back;
        /** NaN when not known. */
        final float kmh;
        /** When both lines of the own lane were surely seen, if that was in the last look for them; else {@link #NO_LINES}. */
        final long linesMs;

        Drive(boolean back, float kmh, long linesMs) {
            this.back = back;
            this.kmh = kmh;
            this.linesMs = linesMs;
        }

        boolean stands() {
            return kmh <= Thresholds.STANDING_MAX;
        }

        /**
         * The scale changes only at some speeds, see {@link Stage.Choice}, and the driver reads the speed elsewhere. The lines stay
         * for a moment, so only {@link CarPainter#differs} knows whether they would change.
         */
        boolean same(Drive o) {
            return back == o.back && stands() == o.stands() && Stage.Choice.step(kmh) == Stage.Choice.step(o.kmh);
        }
    }

    /** The four sides, in the order of Place: front, rear, left, right. */
    static final Place[] SIDES = {Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT};

    final List<Camera> cameras;
    final Say say;
    /** How often the scenes had changed when this state was made. */
    private final long changes;
    private final Side[] sides = new Side[SIDES.length];
    /** Which sides are watched, by all cameras together. */
    final Watched watched = new Watched();
    /** The view from above. */
    final Side around;
    /** Everything in metres, or null. It goes on with the time. */
    final Places places;
    /** What it looked like when this state was made. */
    private final long look;
    private final boolean live, silent, lost;
    final Drive drive;
    /** Radar does not run, so the sides are only drawn, and nothing is said about them. */
    final boolean still;

    /** Radar runs. The view of the inside is left out. */
    CarState(List<Camera> all, Say say) {
        this(all, say, null);
    }

    /** @param outage whether no side has been watched for longer than a moment, or null */
    CarState(List<Camera> all, Say say, Outage.State outage) {
        this(all, say, outage, null, 0);
    }

    CarState(List<Camera> all, Say say, Outage.State outage, Places places, long now) {
        this(all, say, outage, places, now, Drive.UNKNOWN);
    }

    /** @param now on the clock of the places */
    CarState(List<Camera> all, Say say, Outage.State outage, Places places, long now, Drive drive) {
        this.places = places;
        this.drive = drive;
        watched.outage(outage);
        List<Camera> outside = new ArrayList<>();
        for (Camera c : all) {
            if (c.place == Place.INSIDE) continue;
            outside.add(c);
            watched.add(c.place, c.live, c.watch);
        }
        cameras = Collections.unmodifiableList(outside);
        this.say = say;
        long sum = 0;
        for (Camera c : outside) if (c.scene != null) sum += c.scene.changes();
        changes = sum;
        still = outside.isEmpty();
        look = placed() ? places.look(now) : 0;
        around = make(Place.TOP);
        for (Place p : SIDES) sides[p.ordinal()] = make(p);
        boolean any = false;
        for (Camera c : outside) any |= c.live;
        live = any;
        lost = !still && watched.lost();
        silent = !say.message.isEmpty() && (!live || lost && say.alert.isEmpty());
    }

    /** The car alone with unlit cameras, for the time when Radar does not run. */
    static CarState still(Say say) {
        return new CarState(Collections.emptyList(), say);
    }

    /** There are places in metres, and something is recognised in at least one of those pictures now. */
    boolean placed() {
        if (places != null) for (Camera c : cameras) if (c.measured && c.scene != null) return true;
        return false;
    }

    /** At least one picture is live. Without one there is room for the words that say why. */
    boolean live() {
        return live;
    }

    /**
     * No side is watched, and one sentence in the middle says it for all sides. An alert goes before: also without the
     * detector something that moved can be seen.
     */
    boolean silent() {
        return silent;
    }

    /** Something moved, and nobody knows what. There is never more than one alert, so also this is at one place only. */
    boolean moved() {
        for (Side s : sides) if (s.moved) return true;
        return around.moved;
    }

    /** Radar runs and sees nothing at all, which gets a sign of its own. */
    boolean lost() {
        return lost;
    }

    Side side(Place p) {
        return p == Place.TOP ? around : sides[p.ordinal()];
    }

    /**
     * How urgent it is at this side. An alert of the view from above is one for all sides, also for those with a camera of their own:
     * nothing else would show it there.
     */
    AlertLevel level(Place p) {
        AlertLevel level = side(p).level;
        return around.level.compareTo(level) > 0 ? around.level : level;
    }

    /** The worst of all sides. */
    AlertLevel level() {
        AlertLevel worst = around.level;
        for (Side s : sides) if (s.level.compareTo(worst) > 0) worst = s.level;
        return worst;
    }

    private Side make(Place p) {
        boolean moved = false;
        boolean urgent = false;
        AlertLevel level = AlertLevel.NONE;
        for (Camera c : cameras) {
            if (c.place != p) continue;
            moved |= c.moved;
            urgent |= c.urgent();
            if (c.level.compareTo(level) > 0) level = c.level;
        }
        return new Side(watched.side(p), level, moved, watched.camera(p), urgent, answered(watched.camera(p) ? p : Place.TOP));
    }

    private long answered(Place p) {
        long oldest = Long.MAX_VALUE;
        for (Camera c : cameras) {
            if (c.place == p && c.watch.watched()) oldest = Math.min(oldest, c.answeredMs);
        }
        return oldest == Long.MAX_VALUE ? 0 : oldest;
    }

    /** Whether the whole drawing would be the same again, but for what changes with the time alone: see {@link CarPainter#differs}. */
    public boolean same(CarState o) {
        if (!looksLike(o) || !drive.same(o.drive) || (places == null) != (o.places == null)
                || changes != o.changes || look != o.look || cameras.size() != o.cameras.size()) return false;
        for (int i = 0; i < cameras.size(); i++) {
            Camera a = cameras.get(i);
            Camera b = o.cameras.get(i);
            if (!a.id.equals(b.id) || a.place != b.place || a.scene != b.scene || a.onlyUrgent != b.onlyUrgent) return false;
        }
        return true;
    }

    /** Whether the road around the car looks the same: how each side is watched. */
    boolean sameGround(CarState o) {
        if (o == null || still != o.still || silent() != o.silent()) return false;
        for (Place p : SIDES) if (side(p).watch != o.side(p).watch) return false;
        return true;
    }

    /** Whether all that is said and shown about the sides is the same: how each side is watched, the alert and the words. */
    boolean looksLike(CarState o) {
        if (o == null || still != o.still || !say.same(o.say) || silent() != o.silent() || lost() != o.lost() || !around.same(o.around)) return false;
        for (Place p : SIDES) if (!side(p).same(o.side(p))) return false;
        return true;
    }
}
