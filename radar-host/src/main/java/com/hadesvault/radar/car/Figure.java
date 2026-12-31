/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.Marks;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;

/**
 * How one thing looks: its outline, its size and its colours. All are true to scale; only two-wheelers and persons are a little too
 * big, so that nobody overlooks them. Where a figure stands is not known here. {@link Figures} keeps them as pictures.
 * No Android classes.
 */
enum Figure {
    PERSON(25, 10, 1, 1.12f, 0.15f, Drawings::person, Shape.PERSON),
    BICYCLE(26, 49, 1.2f, 1.25f, 0.15f, Drawings::bicycle, Shape.CYCLE),
    MOTORCYCLE(28, 58, 1.14f, 1.25f, 0.15f, Drawings::motorcycle, Shape.MOTO),
    CAR(59, 107, 0.82f, 1, 0.15f, Drawings::car, Shape.SEDAN, Shape.SEDAN_MIRRORS),
    /** The only white one. */
    OWN(59, 107, 0.82f, 1, 0.15f, Drawings::car, Shape.SEDAN, Shape.SEDAN_MIRRORS),
    VAN(60, 121, 0.76f, 1, 0.22f, Drawings::van, Shape.VAN, Shape.VAN_MIRRORS),
    THREE_WHEELER(43, 78, 0.9f, 1, 0.15f, Drawings::threeWheeler, Shape.TUK, Shape.TUK_WHEEL, Shape.TUK_MIRRORS),
    BUS(76, 263, 0.43f, 1, 0.34f, Drawings::bus, Shape.COACH, Shape.COACH_MIRRORS),
    TRUCK(68, 173, 0.61f, 1, 0.34f, Drawings::lorry, Shape.LORRY, Shape.LORRY_MIRRORS),
    TRAIN(56, 180, 0.7f, 1.25f, 0.34f, Drawings::train, Shape.TRAIN_BODY),
    // Some vehicle, by the four forms that Radar tells apart.
    SMALL_VEHICLE(32.5f, 67.5f, 1, 1, 0.15f, (p, c) -> Drawings.form(p, Shape.SMALL, Shape.SMALL_TOP, c), Shape.SMALL),
    VEHICLE(45, 107.5f, 0.82f, 1, 0.15f, (p, c) -> Drawings.form(p, Shape.MIDDLE, Shape.MIDDLE_TOP, c), Shape.MIDDLE),
    LONG_VEHICLE(57.5f, 175, 0.61f, 1, 0.3f, (p, c) -> Drawings.form(p, Shape.LONG, Shape.LONG_TOP, c), Shape.LONG),
    LONGEST_VEHICLE(62.5f, 262.5f, 0.43f, 1, 0.34f, (p, c) -> Drawings.form(p, Shape.LONGEST, Shape.LONGEST_TOP, c), Shape.LONGEST),
    /** A dog, and any animal that is not much bigger. */
    ANIMAL(33, 9, 1, 1.25f, 0.15f, Drawings::dog, Shape.DOG),
    COW(62, 12, 1, 1, 0.15f, Drawings::cow, Shape.COW, Shape.COW_HORNS),
    ELEPHANT(38, 70, 1.4f, 1.55f, 0.2f, Drawings::elephant, Shape.ELEPHANT, Shape.ELEPHANT_TRUNK, Shape.ANIMAL_LEGS),
    THING(27, 27, 1, 1, 0.15f, Drawings::stone, Shape.STONE),
    /** Something moved, and nobody knows what. */
    MOVED(44, 27, 1.1f, 1, 0.15f, Drawings::moved, Shape.MOVED_SPOT, Shape.MOVED_LINES);

    /** What is to be seen at a figure. */
    enum Look {
        SEEN(0),
        /** Not seen for a moment: only a broken outline. */
        EXPECTED(0),
        /** Like {@link #SEEN}, with a line around it. */
        NOTICE(Marks.color(AlertLevel.NOTICE)),
        WARNING(Coat.AMBER.upper),
        DANGER(Coat.RED.upper);

        /** 0 without an alert. */
        final int color;

        Look(int color) {
            this.color = color;
        }

        static Look of(AlertLevel level) {
            return level == AlertLevel.DANGER ? DANGER : level == AlertLevel.WARNING ? WARNING : level == AlertLevel.NOTICE ? NOTICE : SEEN;
        }

        boolean alert() {
            return this == WARNING || this == DANGER;
        }

        private Coat.Colors colors(Coat coat, Figure f) {
            return this == DANGER ? Coat.RED : this == WARNING ? Coat.AMBER : f == OWN ? Coat.OWN : coat.others;
        }
    }

    private interface Drawing {
        void draw(Pen p, Coat.Colors c);
    }

    /** Units of {@link Shape} in one metre. */
    static final float METRE = 50;
    /** A narrow figure with an alert is so much bigger. */
    private static final float ALERT = 1.18f;
    /** In pixels: the dark and the light line around an alert, and its light. */
    private static final float INK_LINE = 5, LIGHT_LINE = 3, GLOW_LINE = 7, GLOW_BLUR = 5;
    private static final float EXPECTED_LINE = 1.7f, DASH = 5, DASH_GAP = 4;
    /** Of the shadow that falls to the lower right, in pixels. */
    private static final float SHADOW_BLUR = 5;
    private static final int BLACK = 0xFF000000;
    private static final Figure[] OF = new Figure[Kind.values().length];

    static {
        for (Kind k : Kind.values()) OF[k.ordinal()] = choose(k);
    }

    /** Half the sides of the ground that it takes, in the units of {@link Shape}. */
    final float halfWidth;
    final float halfLength;
    /** How big it is drawn where nothing is known in metres. */
    final float scale;
    /** So much bigger than true to scale. */
    private final float bigger;
    /** How far its shadow falls, in metres: how high it is. */
    private final float lift;
    private final Drawing drawing;
    final Shape outline;
    /** Parts that reach out of the outline. */
    private final Shape[] beyond;

    Figure(float halfWidth, float halfLength, float scale, float bigger, float lift, Drawing drawing, Shape outline, Shape... beyond) {
        this.halfWidth = halfWidth;
        this.halfLength = halfLength;
        this.scale = scale;
        this.bigger = bigger;
        this.lift = lift;
        this.drawing = drawing;
        this.outline = outline;
        this.beyond = beyond;
    }

    static Figure of(Kind k) {
        return OF[k.ordinal()];
    }

    /** @param along how long it seems to be, in metres: the only thing that a vehicle without a name tells */
    static Figure of(Kind k, float along) {
        if (k != Kind.VEHICLE && k != Kind.VEHICLE_OR_CYCLE) return of(k);
        return along < 3.4f ? SMALL_VEHICLE : along < 5.6f ? VEHICLE : along < 8.7f ? LONG_VEHICLE : LONGEST_VEHICLE;
    }

    private static Figure choose(Kind k) {
        switch (k) {
            case PERSON: return PERSON;
            case BICYCLE: return BICYCLE;
            case MOTORCYCLE: return MOTORCYCLE;
            case CAR: return CAR;
            case VAN: return VAN;
            case THREE_WHEELER: return THREE_WHEELER;
            case BUS: return BUS;
            case TRUCK: return TRUCK;
            case TRAIN: return TRAIN;
            case VEHICLE_OR_CYCLE: return SMALL_VEHICLE;
            case ELEPHANT: return ELEPHANT;
            case COW: case HORSE: return COW;
            default: return k.group == Kind.Group.VEHICLE ? VEHICLE : k.group == Kind.Group.ANIMAL ? ANIMAL : THING;
        }
    }

    /** All have their true size in their figure already. */
    static float size(Kind k) {
        return 1;
    }

    /** It stands upright on its place, reaches up from there and is never turned. */
    boolean upright() {
        return this == PERSON || this == ANIMAL || this == COW;
    }

    private boolean narrow() {
        return this == MOTORCYCLE || this == BICYCLE;
    }

    /** Units of {@link Shape} to pixels. @param metre pixels of one metre */
    float scale(float metre, Look look) {
        return metre / METRE * bigger * (look.alert() && narrow() ? ALERT : 1);
    }

    /** Pixels from its place to the left, upper, right and lower edge of all that {@link #paint} draws. @param turn 0, 90, 180 or 270 */
    float[] room(float metre, int turn, Look look) {
        float scale = scale(metre, look);
        float[] all = outline.bounds().clone();
        for (Shape s : beyond) wider(all, s.bounds());
        if (upright()) wider(all, new float[]{-halfWidth, -halfLength, halfWidth, halfLength});
        // A line lies half outside.
        for (int i = 0; i < 4; i++) all[i] = (all[i] + (i < 2 ? -5 : 5)) * scale;
        for (int i = 0; i < (turn / 90 & 3); i++) all = new float[]{-all[3], all[0], -all[1], all[2]};
        float line = look.color == 0 ? 2 : look == Look.NOTICE ? LIGHT_LINE : GLOW_LINE / 2 + 2 * GLOW_BLUR;
        float shadow = look == Look.EXPECTED ? 0 : 2 * SHADOW_BLUR;
        float fall = look == Look.EXPECTED ? 0 : lift * metre;
        if (upright()) wider(all, new float[]{-metre * 0.4f, 0, metre * 0.6f + 2, metre * 0.16f + 2});
        all[0] -= Math.max(line, shadow - fall / 2);
        all[1] -= Math.max(line, upright() ? 0 : shadow - fall);
        all[2] += Math.max(line, shadow + fall / 2);
        all[3] += Math.max(line, shadow + fall);
        return all;
    }

    private static void wider(float[] all, float[] more) {
        for (int i = 0; i < 4; i++) all[i] = i < 2 ? Math.min(all[i], more[i]) : Math.max(all[i], more[i]);
    }

    /**
     * Draws it with its shadow at 0, 0, one unit of the pen for a pixel. The shadow falls to the same side however it is turned.
     * Slow, for {@link Figures}.
     */
    void paint(Pen p, Coat coat, float metre, int turn, Look look) {
        float scale = scale(metre, look);
        if (look == Look.EXPECTED) {
            p.push(0, 0, scale, turn);
            p.fill(outline, Coat.part(coat.light, 0.05f));
            p.dashes(outline, Coat.part(coat.light, 0.62f), EXPECTED_LINE / scale, DASH / scale, DASH_GAP / scale);
            p.pop();
            return;
        }
        if (upright()) {
            p.push(metre * 0.1f, 1, metre / METRE, 0);
            p.soft(Shape.SPOT, Coat.part(BLACK, 0.6f), 0, 2 * METRE / metre);
            p.pop();
        } else {
            shadow(p, 0, 1, scale, turn, 1, narrow() ? 0.5f : 0.75f);
            shadow(p, lift * metre / 2, lift * metre, scale, turn, SHADOW_BLUR, 0.62f);
        }
        p.push(0, 0, scale, turn);
        if (look.alert()) p.soft(outline, Coat.part(look.color, 0.7f), GLOW_LINE / scale, GLOW_BLUR / scale);
        body(p, look, look.colors(coat, this), scale);
        p.pop();
    }

    private void shadow(Pen p, float x, float y, float scale, int turn, float blur, float strength) {
        p.push(x, y, 1, 0);
        p.push(0, 0, scale, turn);
        p.soft(outline, Coat.part(BLACK, strength), 0, blur / scale);
        p.pop();
        p.pop();
    }

    private void body(Pen p, Look look, Coat.Colors c, float scale) {
        if (look.alert()) {
            p.stroke(outline, Coat.INK, INK_LINE / scale);
            p.stroke(outline, c.shine, LIGHT_LINE / scale);
        } else if (look == Look.NOTICE) {
            p.stroke(outline, look.color, 2 * LIGHT_LINE / scale);
        }
        drawing.draw(p, c);
    }

    /** Its form in one colour, for the moment until its picture is ready. The caller has moved, turned and scaled the pen. */
    void plain(Pen p, Coat coat, Look look, float tone, float strength, float scale) {
        if (look == Look.EXPECTED) {
            p.stroke(outline, Coat.part(coat.light, 0.4f * strength), EXPECTED_LINE / scale);
            return;
        }
        if (look.alert()) p.stroke(outline, Coat.INK, INK_LINE / scale);
        Coat.Colors c = look.colors(coat, this);
        p.fill(outline, Coat.part(Coat.mix(coat.ground, c.upper, tone), strength));
        if (look == Look.NOTICE) p.stroke(outline, look.color, LIGHT_LINE / scale);
    }

    // --- Only for a surface without places in metres

    /** How wide the outline of a symbol is at an alert. The level shows in the colour and in the width. */
    static float outline(AlertLevel level) {
        return level == AlertLevel.DANGER ? 9 : level == AlertLevel.WARNING ? 7 : level == AlertLevel.NOTICE ? 4.5f : 0;
    }

    void draw(Pen p, AlertLevel level, float scale) {
        draw(p, level, scale, 1, false);
    }

    /** Slow. After the caller has moved, turned and scaled the pen. @param soft its place is rough */
    void draw(Pen p, AlertLevel level, float scale, float tone, boolean soft) {
        Look look = Look.of(level);
        if (tone < 1 || soft) plain(p, Coat.GRAPHITE, look, tone, soft ? 0.6f : 1, scale);
        else body(p, look, look.colors(Coat.GRAPHITE, this), scale);
    }

    static int mix(int a, int b, float part) {
        return Coat.mix(a, b, part);
    }
}
