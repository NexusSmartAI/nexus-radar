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
import com.hadesvault.radar.core.car.Turn;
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
        final AlertLevel level;
        /** Something moved in its picture, and nobody knows what. */
        final boolean moved;
        /** What it sees has a place in metres. */
        final boolean measured;

        Camera(String id, Place place, boolean live, Watch watch, Scene scene, AlertLevel level, boolean moved) {
            this(id, place, live, watch, scene, level, moved, false);
        }

        Camera(String id, Place place, boolean live, Watch watch, Scene scene, AlertLevel level, boolean moved, boolean measured) {
            this.measured = measured;
            this.id = id;
            this.place = place;
            this.live = live;
            this.watch = watch;
            this.scene = live ? scene : null;
            this.level = level;
            this.moved = live && moved;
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

        Side(Watch watch, AlertLevel level, boolean moved, boolean camera) {
            this.watch = watch;
            this.level = level;
            this.moved = moved;
            this.camera = camera;
        }

        boolean same(Side o) {
            return watch == o.watch && level == o.level && moved == o.moved && camera == o.camera;
        }
    }

    /** The four sides, in the order of Place: front, rear, left, right. */
    static final Place[] SIDES = {Place.FRONT, Place.REAR, Place.LEFT, Place.RIGHT};

    final List<Camera> cameras;
    final Say say;
    /** The turn signal of the own car. Only LEFT and RIGHT are drawn. */
    final Turn turn;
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
        this(all, say, Turn.NONE, null);
    }

    /** @param outage how long there has been no picture at all, or null */
    CarState(List<Camera> all, Say say, Turn turn, Outage.State outage) {
        this(all, say, turn, outage, null, 0);
    }

    /** @param now on the clock of the places */
    CarState(List<Camera> all, Say say, Turn turn, Outage.State outage, Places places, long now) {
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
        this.turn = turn;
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

    /** No picture at all, and one sentence in the middle says why for all sides. */
    boolean silent() {
        return !say.message.isEmpty() && !live();
    }

    /** Something moved, and nobody knows what. There is never more than one alert, so also this is at one place only. */
    boolean moved() {
        for (Side s : sides) if (s.moved) return true;
        return around.moved;
    }

    /** Radar runs and has no picture at all, which gets a sign of its own. */
    boolean lost() {
        return !still && watched.title() == Watched.Title.NO_PICTURES;
    }

    Side side(Place p) {
        return p == Place.TOP ? around : sides[p.ordinal()];
    }

    private Side make(Place p) {
        boolean moved = false;
        AlertLevel level = AlertLevel.NONE;
        for (Camera c : cameras) {
            if (c.place != p) continue;
            moved |= c.moved;
            if (c.level.compareTo(level) > 0) level = c.level;
        }
        return new Side(watched.side(p), level, moved, watched.camera(p));
    }

    /** Whether the whole drawing would be the same again. Never while the turn signal blinks. */
    public boolean same(CarState o) {
        if (!looksLike(o) || turn != o.turn || turn == Turn.LEFT || turn == Turn.RIGHT || !say.same(o.say)
                || changes != o.changes || look != o.look || cameras.size() != o.cameras.size()) return false;
        for (int i = 0; i < cameras.size(); i++) {
            Camera a = cameras.get(i);
            Camera b = o.cameras.get(i);
            if (!a.id.equals(b.id) || a.place != b.place || a.scene != b.scene) return false;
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
