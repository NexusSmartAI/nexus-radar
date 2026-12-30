/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.Marks;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;

/**
 * How one thing looks from above: its parts, colours and size. It is one figure with one outline, and an alert colours that
 * outline. Where a figure stands, how it is turned and how big it is there is not known here; that is the matter of
 * {@link Things}. All vehicles of others have the same colours, so that a colour never seems to mean something.
 * No Android classes, and nothing here needs memory while drawing.
 */
enum Figure {
    PERSON(34, 32, 1.05f, line(Shape.PERSON_STEP, Figure.GREY, 15), line(Shape.PERSON_ARMS, Figure.PEOPLE, 10),
            area(Shape.PERSON_SHOULDERS, Figure.PEOPLE), detail(Shape.PERSON_HEAD, Figure.GLASS, 5),
            detail(Shape.PERSON_HEAD, Figure.PEOPLE, 0)),
    BICYCLE(28, 60, 1, line(Shape.CYCLE_WHEELS, Figure.BODY, 9), line(Shape.CYCLE_FRAME, Figure.BODY, 7),
            line(Shape.RIDER_ARMS, Figure.PEOPLE, 8), area(Shape.RIDER, Figure.PEOPLE),
            detail(Shape.RIDER_HEAD, Figure.GLASS, 5), detail(Shape.RIDER_HEAD, Figure.PEOPLE, 0)),
    MOTORCYCLE(30, 63, 1.05f, line(Shape.CYCLE_WHEELS, Figure.GREY, 15), line(Shape.CYCLE_FRAME, Figure.BODY, 9),
            area(Shape.MOTORCYCLE_TANK, Figure.BODY), line(Shape.RIDER_ARMS, Figure.PEOPLE, 8),
            area(Shape.RIDER, Figure.PEOPLE), detail(Shape.RIDER_HEAD, Figure.GLASS, 5),
            detail(Shape.RIDER_HEAD, Figure.PEOPLE, 0)),
    CAR(72, 122, 0.72f, area(Shape.CAR_BODY, Figure.BODY), detail(Shape.CAR_GLASS, Figure.GLASS, 0)),
    VAN(72, 122, 0.75f, area(Shape.VEHICLE_BODY, Figure.BODY), detail(Shape.VAN_GLASS, Figure.GLASS, 0)),
    THREE_WHEELER(48, 98, 0.72f, line(Shape.THREE_WHEELER_WHEELS, Figure.GREY, 12),
            area(Shape.THREE_WHEELER_BODY, Figure.BODY), detail(Shape.THREE_WHEELER_ROOF, Figure.GREY, 0)),
    BUS(74, 162, 0.7f, area(Shape.BUS_BODY, Figure.BODY), detail(Shape.BUS_GLASS, Figure.GLASS, 0)),
    TRUCK(72, 152, 0.7f, area(Shape.TRUCK_CAB, Figure.BODY), area(Shape.TRUCK_BOX, Figure.BODY),
            detail(Shape.TRUCK_GLASS, Figure.GLASS, 0), detail(Shape.TRUCK_LINES, Figure.GREY, 5)),
    TRAIN(56, 182, 0.7f, area(Shape.TRAIN_BODY, Figure.BODY), detail(Shape.TRAIN_GLASS, Figure.GLASS, 0)),
    /** Any vehicle: only what all of them have. */
    VEHICLE(58, 122, 0.72f, area(Shape.VEHICLE_BODY, Figure.BODY), detail(Shape.VEHICLE_GLASS, Figure.GLASS, 0)),
    ANIMAL(24, 60, 0.95f, line(Shape.ANIMAL_LEGS, Figure.COAT_DARK, 8), area(Shape.ANIMAL_BODY, Figure.COAT),
            area(Shape.ANIMAL_HEAD, Figure.COAT_DARK)),
    ELEPHANT(30, 78, 1.4f, line(Shape.ELEPHANT_TRUNK, Figure.COAT_DARK, 8), line(Shape.ANIMAL_LEGS, Figure.COAT_DARK, 8),
            area(Shape.ELEPHANT_EARS, Figure.COAT_DARK), area(Shape.ANIMAL_BODY, Figure.COAT),
            area(Shape.ANIMAL_HEAD, Figure.COAT)),
    THING(30, 30, 0.9f, area(Shape.THING, Figure.BODY), detail(Shape.THING_LINES, Figure.GREY, 5)),
    /** Something moved, and nobody knows what. */
    MOVED(44, 27, 1.1f, line(Shape.MOVED_LINES, Figure.PEOPLE, 6), area(Shape.MOVED_SPOT, Figure.PEOPLE),
            detail(Shape.MOVED_QUESTION, Figure.GLASS, 7), detail(Shape.MOVED_POINT, Figure.GLASS, 0));

    // Calm, light and cool on the dark ground. The own car is the only warm one.
    static final int PEOPLE = 0xFFF3F6F8;
    static final int BODY = 0xFFB4C3D0;
    static final int GREY = 0xFF7E8D9B;
    static final int GLASS = 0xFF16202A;
    static final int COAT = 0xFFD8D3C8;
    private static final int COAT_DARK = 0xFFA39C8E;

    /** Dark around each figure, so that its outline can be seen on every ground. In units of the drawing. */
    private static final float HALO = 4;
    /** Of a figure at a rough place: how pale its edge is, and how much its lines are lost in it. */
    private static final float EDGE = 0.4f, BLUR = 0.55f;
    private static final Figure[] OF = new Figure[Kind.values().length];

    static {
        for (Kind k : Kind.values()) OF[k.ordinal()] = choose(k);
    }

    /** Half the sides of the figure without its outline, in the units of {@link Shape}. */
    final float halfWidth;
    final float halfLength;
    /** How big it is drawn where there is enough room. Small things are a little too big, so that nobody overlooks them. */
    final float scale;
    private final Part[] parts;

    Figure(float halfWidth, float halfLength, float scale, Part... parts) {
        this.halfWidth = halfWidth;
        this.halfLength = halfLength;
        this.scale = scale;
        this.parts = parts;
    }

    static Figure of(Kind k) {
        return OF[k.ordinal()];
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
            case ELEPHANT: return ELEPHANT;
            default: return k.group == Kind.Group.VEHICLE ? VEHICLE : k.group == Kind.Group.ANIMAL ? ANIMAL : THING;
        }
    }

    /** How much bigger or smaller than its figure this kind is. */
    static float size(Kind k) {
        switch (k) {
            case CAT: return 0.65f;
            case DOG: return 0.8f;
            case SHEEP: return 0.9f;
            case COW: case HORSE: return 1.2f;
            default: return 1;
        }
    }

    /** How wide the coloured outline of an alert is, in units of the drawing. The level shows in the colour and in the width. */
    static float outline(AlertLevel level) {
        return level == AlertLevel.DANGER ? 9 : level == AlertLevel.WARNING ? 7 : level == AlertLevel.NOTICE ? 4.5f : 0;
    }

    /**
     * Draws it at 0, 0 with its front up, after the caller has moved, turned and scaled the pen.
     *
     * @param scale of the pen, because the outline has the same width around small and big figures
     */
    void draw(Pen p, AlertLevel level, float scale) {
        draw(p, level, scale, 1, false);
    }

    /**
     * @param tone 1 as bright as usual, 0 like the ground
     * @param soft its place is rough: a pale edge around it and no clear lines in it
     */
    void draw(Pen p, AlertLevel level, float scale, float tone, boolean soft) {
        float outline = outline(level) / scale;
        around(p, 0xFF000000 | CarDrawing.GROUND, outline + HALO / scale);
        if (outline > 0) around(p, Marks.color(level), outline);
        else if (soft) around(p, mix(CarDrawing.GROUND, BODY, tone * EDGE), HALO / scale);
        for (Part part : parts) {
            int color = soft && part.inside ? mix(part.color, BODY, BLUR) : part.color;
            part.draw(p, tone < 1 ? mix(CarDrawing.GROUND, color, tone) : color, 0);
        }
    }

    /** @param part 0 only the first colour, 1 only the second */
    static int mix(int a, int b, float part) {
        int sum = 0xFF;
        for (int i = 16; i >= 0; i -= 8) {
            int x = a >> i & 255;
            sum = sum << 8 | Math.round(x + ((b >> i & 255) - x) * part);
        }
        return sum;
    }

    private void around(Pen p, int color, float more) {
        for (Part part : parts) if (!part.inside) part.draw(p, color, more);
    }

    private static Part area(Shape shape, int color) {
        return new Part(shape, color, 0, true, false);
    }

    private static Part line(Shape shape, int color, float width) {
        return new Part(shape, color, width, false, false);
    }

    /** Lies inside of the others, so the outline does not need it. @param width 0 to fill it */
    private static Part detail(Shape shape, int color, float width) {
        return new Part(shape, color, width, width == 0, true);
    }

    private static final class Part {
        final Shape shape;
        final int color;
        final float width;
        final boolean filled;
        final boolean inside;

        Part(Shape shape, int color, float width, boolean filled, boolean inside) {
            this.shape = shape;
            this.color = color;
            this.width = width;
            this.filled = filled;
            this.inside = inside;
        }

        /** @param more so much bigger on all sides */
        void draw(Pen p, int color, float more) {
            // The figure itself covers the middle, so for the outline a line is enough.
            if (filled && more == 0) p.fill(shape, color);
            else p.stroke(shape, color, width + 2 * more);
        }
    }
}
