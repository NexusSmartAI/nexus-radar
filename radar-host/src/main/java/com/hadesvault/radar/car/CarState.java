/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.Symbols;
import com.hadesvault.radar.core.Scene;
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
        /** What keeps the picture away, in one or two words; empty while live or when nobody knows. */
        final String problem;
        /** Null when nothing is recognised now, for whatever reason. */
        final Scene scene;
        final AlertLevel level;
        /** Something moved in its picture, and nobody knows what. */
        final boolean moved;

        Camera(String id, Place place, boolean live, String problem, Scene scene, AlertLevel level, boolean moved) {
            this.id = id;
            this.place = place;
            this.live = live;
            this.problem = live ? "" : problem;
            this.scene = live ? scene : null;
            this.level = level;
            this.moved = live && moved;
        }
    }

    /** The lines of text. All can be empty. */
    public static final class Say {
        public static final Say NOTHING = new Say(AlertLevel.NONE, "", "", Symbols.NONE, "", "", "", "");
        final AlertLevel level;
        final String alert;
        final String alertBrief;
        final int symbol;
        /** Why a live picture shows nothing found. */
        final String note;
        final String noteBrief;
        /** What to say when there is no picture at all, and what helps then. */
        final String message;
        final String hint;

        boolean same(Say o) {
            return level == o.level && symbol == o.symbol && alert.equals(o.alert) && alertBrief.equals(o.alertBrief)
                    && note.equals(o.note) && noteBrief.equals(o.noteBrief) && message.equals(o.message) && hint.equals(o.hint);
        }

        public Say(AlertLevel level, String alert, String alertBrief, int symbol, String note, String noteBrief,
                String message, String hint) {
            this.level = level;
            this.alert = alert;
            this.alertBrief = alertBrief;
            this.symbol = symbol;
            this.note = note;
            this.noteBrief = noteBrief;
            this.message = message;
            this.hint = hint;
        }
    }

    /** How a side is watched. */
    enum Light {
        /** No camera looks there. */
        NONE,
        /** Its camera gives no live picture. */
        DARK,
        /** Live, but nothing can be recognised now, or one of two cameras gives no picture. */
        WEAK,
        LIT,
        /** Only the view from above, which has a light of its own, shows this side. */
        AROUND
    }

    static final class Side {
        final Light light;
        final String problem;
        final AlertLevel level;
        final boolean moved;
        /** Any camera of its own. */
        final boolean camera;

        Side(Light light, String problem, AlertLevel level, boolean moved, boolean camera) {
            this.light = light;
            this.problem = problem;
            this.level = level;
            this.moved = moved;
            this.camera = camera;
        }

        boolean same(Side o) {
            return light == o.light && problem.equals(o.problem) && level == o.level && moved == o.moved
                    && camera == o.camera;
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
    /** The view from above. NONE without one. */
    final Side around;
    /** Radar does not run, so the sides are only drawn, and nothing is said about them. */
    final boolean still;

    /** Radar runs. The view of the inside is left out. */
    CarState(List<Camera> all, Say say) {
        this(all, say, Turn.NONE);
    }

    CarState(List<Camera> all, Say say, Turn turn) {
        List<Camera> outside = new ArrayList<>();
        for (Camera c : all) {
            if (c.place != Place.INSIDE) outside.add(c);
        }
        cameras = Collections.unmodifiableList(outside);
        this.say = say;
        this.turn = turn;
        long sum = 0;
        for (Camera c : outside) if (c.scene != null) sum += c.scene.changes();
        changes = sum;
        still = outside.isEmpty();
        around = side(Place.TOP, null);
        for (Place p : SIDES) sides[p.ordinal()] = side(p, around);
    }

    /** The car alone with unlit cameras, for the time when Radar does not run. */
    static CarState still(Say say) {
        return new CarState(Collections.emptyList(), say);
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

    Side side(Place p) {
        return p == Place.TOP ? around : sides[p.ordinal()];
    }

    private Side side(Place p, Side above) {
        boolean any = false;
        boolean live = false;
        boolean dark = false;
        boolean blind = false;
        boolean moved = false;
        String problem = "";
        AlertLevel level = AlertLevel.NONE;
        for (Camera c : cameras) {
            if (c.place != p) continue;
            any = true;
            live |= c.live;
            dark |= !c.live;
            blind |= c.live && c.scene == null;
            moved |= c.moved;
            if (!c.live && problem.isEmpty()) problem = c.problem;
            if (c.level.compareTo(level) > 0) level = c.level;
        }
        if (any) {
            Light light = !live ? Light.DARK : dark || blind ? Light.WEAK : Light.LIT;
            return new Side(light, problem, level, moved, true);
        }
        if (above == null || above.light == Light.NONE) return new Side(Light.NONE, "", level, false, false);
        // The view from above shows all sides, so its fault is the fault of each side.
        return new Side(above.light == Light.DARK ? Light.DARK : Light.AROUND, above.problem, AlertLevel.NONE, false, false);
    }

    /** Whether one of the cameras of this side gives no picture; also when another one of it does. */
    boolean missing(Place p) {
        for (Camera c : cameras) {
            if (!c.live && (c.place == p || c.place == Place.TOP && !side(p).camera)) return true;
        }
        return false;
    }

    /** Whether the whole drawing would be the same again. Never while the turn signal blinks. */
    public boolean same(CarState o) {
        if (!looksLike(o) || turn != o.turn || turn == Turn.LEFT || turn == Turn.RIGHT || !say.same(o.say)
                || changes != o.changes || cameras.size() != o.cameras.size()) return false;
        for (int i = 0; i < cameras.size(); i++) {
            Camera a = cameras.get(i);
            Camera b = o.cameras.get(i);
            if (!a.id.equals(b.id) || a.place != b.place || a.scene != b.scene) return false;
        }
        return true;
    }

    /** Whether the ground and the cones look the same, so that they need not be drawn again. */
    boolean looksLike(CarState o) {
        if (o == null || still != o.still || silent() != o.silent() || !around.same(o.around) || missing(Place.TOP) != o.missing(Place.TOP)) return false;
        for (Place p : SIDES) {
            if (!side(p).same(o.side(p)) || missing(p) != o.missing(p)) return false;
        }
        return true;
    }
}
