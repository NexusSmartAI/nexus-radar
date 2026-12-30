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

        Camera(String id, Place place, boolean live, Watch watch, Scene scene, AlertLevel level, boolean moved) {
            this(id, place, live, watch, scene, false, level, moved);
        }

        Camera(String id, Place place, boolean live, Watch watch, Scene scene, boolean onlyUrgent, AlertLevel level, boolean moved) {
            this(id, place, live, watch, scene, onlyUrgent, level, moved, false);
        }

        Camera(String id, Place place, boolean live, Watch watch, Scene scene, boolean onlyUrgent, AlertLevel level, boolean moved,
                boolean measured) {
            this.measured = measured;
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

        boolean same(Say o) {
            return level == o.level && alert.equals(o.alert) && alertBrief.equals(o.alertBrief)
                    && message.equals(o.message) && hint.equals(o.hint);
        }

        public Say(AlertLevel level, String alert, String alertBrief, String message, String hint) {
            this.level = level;
            this.alert = alert;
            this.alertBrief = alertBrief;
            this.message = message;
            this.hint = hint;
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

        Side(Watch watch, AlertLevel level, boolean moved, boolean camera, boolean urgent) {
            this.watch = watch;
            this.level = level;
            this.moved = moved;
            this.camera = camera;
            this.urgent = urgent;
        }

        boolean same(Side o) {
            return watch == o.watch && level == o.level && moved == o.moved && camera == o.camera && urgent == o.urgent;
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

    /** @param now on the clock of the places */
    CarState(List<Camera> all, Say say, Outage.State outage, Places places, long now) {
        this.places = places;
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
        for (Camera c : cameras) if (c.live) return true;
        return false;
    }

    /**
     * No side is watched, and one sentence in the middle says it for all sides. An alert goes before: also without the
     * detector something that moved can be seen.
     */
    boolean silent() {
        return !say.message.isEmpty() && (!live() || lost() && say.alert.isEmpty());
    }

    /** Something moved, and nobody knows what. There is never more than one alert, so also this is at one place only. */
    boolean moved() {
        for (Side s : sides) if (s.moved) return true;
        return around.moved;
    }

    /** Radar runs and sees nothing at all, which gets a sign of its own. */
    boolean lost() {
        return !still && watched.lost();
    }

    Side side(Place p) {
        return p == Place.TOP ? around : sides[p.ordinal()];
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
        return new Side(watched.side(p), level, moved, watched.camera(p), urgent);
    }

    /** Whether the whole drawing would be the same again. */
    public boolean same(CarState o) {
        if (!looksLike(o) || !say.same(o.say)
                || changes != o.changes || look != o.look || cameras.size() != o.cameras.size()) return false;
        for (int i = 0; i < cameras.size(); i++) {
            Camera a = cameras.get(i);
            Camera b = o.cameras.get(i);
            if (!a.id.equals(b.id) || a.place != b.place || a.scene != b.scene || a.onlyUrgent != b.onlyUrgent) return false;
        }
        return true;
    }

    /** Whether the ground and the cones look the same, so that they need not be drawn again. */
    boolean looksLike(CarState o) {
        if (o == null || still != o.still || (places == null) != (o.places == null) || silent() != o.silent() || lost() != o.lost() || !around.same(o.around)) return false;
        for (Place p : SIDES) if (!side(p).same(o.side(p))) return false;
        return true;
    }
}
