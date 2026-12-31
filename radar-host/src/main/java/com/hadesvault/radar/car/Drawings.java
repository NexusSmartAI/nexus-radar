/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import static com.hadesvault.radar.car.Coat.mix;
import static com.hadesvault.radar.car.Coat.part;

/**
 * How each figure is put together, in the units of {@link Shape} and without its shadow. Slow and full of gradients, so it is drawn
 * only into the pictures of {@link Figures}.
 */
final class Drawings {
    private static final int BLACK = 0xFF000000, WHEEL = 0xFF08090A, TYRE = 0xFF0A0B0D;
    /** The rear lamps of the own car, dark red. */
    private static final int OWN_LAMP = 0xFF8E4A4C;

    private Drawings() {
    }

    // --- What all of them share

    /** Round at both sides: light on its shoulders. */
    private static Fade body(Shape s, Coat.Colors c, int shine) {
        int edge = mix(c.lower, c.upper, 0.5f);
        return Fade.across(s, new int[]{c.lower, edge, shine, c.upper, mix(c.upper, shine, 0.55f), c.upper, shine, edge, c.lower},
                0, 0.07f, 0.17f, 0.34f, 0.5f, 0.66f, 0.83f, 0.93f, 1);
    }

    /** With darker ends and a fine dark edge. */
    private static void body(Pen p, Shape s, Coat.Colors c, float front, float frontEnd, float rearBegin, float rear) {
        p.fill(s, body(s, c, c.shine));
        ends(p, s, front, frontEnd, rearBegin, rear);
        rim(p, s, c);
    }

    private static void ends(Pen p, Shape s, float front, float frontEnd, float rearBegin, float rear) {
        p.fill(s, Fade.down(s, new int[]{part(BLACK, front), 0, 0, part(BLACK, rear)}, 0, frontEnd, rearBegin, 1));
    }

    private static void rim(Pen p, Shape s, Coat.Colors c) {
        p.stroke(s, part(mix(c.lower, BLACK, 0.45f), 0.55f), 2.2f);
    }

    private static void roof(Pen p, Shape s, Coat.Colors c) {
        int edge = mix(c.upper, c.lower, 0.25f);
        p.fill(s, Fade.across(s, new int[]{edge, c.upper, c.shine, c.upper, edge}, 0, 0.18f, 0.5f, 0.82f, 1));
    }

    private static void glass(Pen p, Shape s, Coat.Colors c) {
        p.fill(s, Fade.slant(s, new int[]{c.mirror, c.glass, mix(c.glass, c.mirror, 0.55f), c.glass, c.glass}, 0, 0.42f, 0.5f, 0.58f, 1));
    }

    private static void windows(Pen p, Shape s, Coat.Colors c) {
        p.fill(s, mix(c.glass, c.mirror, 0.3f));
    }

    private static int half(Coat.Colors c) {
        return mix(c.lower, c.upper, 0.5f);
    }

    // --- Vehicles

    static void car(Pen p, Coat.Colors c) {
        p.fill(Shape.SEDAN_MIRRORS, half(c));
        p.fill(Shape.SEDAN_WHEELS, WHEEL);
        body(p, Shape.SEDAN, c, 0.3f, 0.2f, 0.85f, 0.38f);
        p.stroke(Shape.SEDAN_CREASES, part(c.lower, 0.7f), 1.8f);
        p.stroke(Shape.SEDAN_EDGES, part(c.shine, 0.8f), 2);
        p.stroke(Shape.SEDAN_BONNET, part(c.dark, 0.6f), 1.5f);
        p.fill(Shape.SEDAN_LAMPS, c.lamp);
        p.fill(Shape.SEDAN_REAR_LAMPS, c == Coat.OWN ? OWN_LAMP : mix(c.lower, c.dark, 0.55f));
        glass(p, Shape.SEDAN_SCREEN, c);
        glass(p, Shape.SEDAN_REAR_SCREEN, c);
        windows(p, Shape.SEDAN_WINDOWS, c);
        roof(p, Shape.SEDAN_ROOF, c);
        p.stroke(Shape.SEDAN_ROOF_FRONT, part(c.lamp, 0.75f), 1.6f);
        p.stroke(Shape.SEDAN_ROOF_END, part(c.dark, 0.45f), 1.2f);
        p.fill(Shape.SEDAN_AERIAL, part(c.dark, 0.7f));
        p.stroke(Shape.SEDAN_BOOT, part(c.lower, 0.8f), 1.6f);
    }

    static void van(Pen p, Coat.Colors c) {
        p.fill(Shape.VAN_MIRRORS, c.lower);
        p.fill(Shape.VAN_WHEELS, WHEEL);
        body(p, Shape.VAN, c, 0.28f, 0.06f, 0.94f, 0.4f);
        p.fill(Shape.VAN_LAMPS, c.lamp);
        p.fill(Shape.VAN_REAR_LAMPS, mix(c.lower, c.dark, 0.6f));
        glass(p, Shape.VAN_SCREEN, c);
        windows(p, Shape.VAN_WINDOWS, c);
        roof(p, Shape.VAN_ROOF, c);
        p.stroke(Shape.VAN_CREASES, part(c.lower, 0.6f), 2.2f);
        p.stroke(Shape.VAN_EDGES, part(c.lamp, 0.6f), 1.2f);
        p.box(-13, -36, 13, -14, 4, part(c.lower, 0.8f), 2);
        p.stroke(Shape.VAN_ROOF_FRONT, part(c.lamp, 0.7f), 1.6f);
        glass(p, Shape.VAN_REAR_SCREEN, c);
    }

    static void bus(Pen p, Coat.Colors c) {
        p.stroke(Shape.COACH_ARMS, c.dark, 4);
        p.fill(Shape.COACH_MIRRORS, c.lower);
        p.fill(Shape.COACH_WHEELS, WHEEL);
        body(p, Shape.COACH, c, 0.25f, 0.03f, 0.97f, 0.4f);
        glass(p, Shape.COACH_SCREEN, c);
        p.fill(Shape.COACH_WINDOWS, c.glass);
        roof(p, Shape.COACH_ROOF, c);
        p.stroke(Shape.COACH_SEAMS, part(c.lower, 0.5f), 1.7f);
        coolingUnit(p, -150, c);
        coolingUnit(p, 96, c);
        for (int y = -60; y <= 28; y += 88) {
            p.box(-19, y, 19, y + 34, 5, c.lower, 2.4f);
            p.push(0, y, 1, 0);
            p.fill(Shape.COACH_HATCH, part(c.shine, 0.5f));
            p.pop();
        }
        p.fill(Shape.COACH_LAMPS, c.lamp);
        p.fill(Shape.COACH_REAR_LAMPS, mix(c.lower, c.dark, 0.6f));
    }

    private static void coolingUnit(Pen p, float y, Coat.Colors c) {
        p.push(0, y, 1, 0);
        p.push(0, 4, 1, 0);
        p.soft(Shape.COACH_UNIT, part(BLACK, 0.5f), 0, 2);
        p.pop();
        p.fill(Shape.COACH_UNIT, Fade.down(Shape.COACH_UNIT, new int[]{c.shine, mix(c.upper, c.lower, 0.35f)}, 0, 1));
        p.box(-29, 1, 29, 51, 6.5f, part(c.lower, 0.8f), 1.6f);
        p.stroke(Shape.COACH_VENTS, part(c.dark, 0.55f), 3.4f);
        p.pop();
    }

    static void lorry(Pen p, Coat.Colors c) {
        p.stroke(Shape.LORRY_ARMS, c.dark, 3.6f);
        p.fill(Shape.LORRY_MIRRORS, c.lower);
        p.fill(Shape.LORRY_WHEELS, WHEEL);
        p.box(-24, -104, 24, -84, 2, TYRE, 0);
        body(p, Shape.LORRY_CAB, c, 0.3f, 0.14f, 0.85f, 0.35f);
        glass(p, Shape.LORRY_SCREEN, c);
        roof(p, Shape.LORRY_ROOF, c);
        p.fill(Shape.LORRY_WINDOWS, c.glass);
        p.fill(Shape.LORRY_LAMPS, c.lamp);
        p.soft(Shape.LORRY_BOX, part(BLACK, 0.6f), 0, 2);
        int edge = mix(c.lower, BLACK, 0.1f);
        p.fill(Shape.LORRY_BOX, Fade.across(Shape.LORRY_BOX, new int[]{edge, c.lower, c.upper, c.shine, c.upper, c.lower, edge},
                0, 0.1f, 0.13f, 0.5f, 0.87f, 0.9f, 1));
        rim(p, Shape.LORRY_BOX, c);
        p.stroke(Shape.LORRY_RIDGES, part(c.lower, 0.7f), 3.4f);
        p.stroke(Shape.LORRY_LIGHTS, part(c.lamp, 0.55f), 1.6f);
        p.stroke(Shape.LORRY_FRONT, part(c.lamp, 0.6f), 2);
    }

    static void threeWheeler(Pen p, Coat.Colors c) {
        p.fill(Shape.TUK_WHEEL, TYRE);
        p.stroke(Shape.TUK_WHEEL, c.upper, 2);
        p.fill(Shape.TUK_WHEELS, WHEEL);
        p.stroke(Shape.TUK_WHEELS, c.lower, 1.4f);
        p.stroke(Shape.TUK_ARMS, c.upper, 3);
        p.fill(Shape.TUK_MIRRORS, c.shine);
        body(p, Shape.TUK, c, 0.18f, 0.12f, 0.93f, 0.4f);
        p.circle(0, -57, 4.4f, c.lamp, 0);
        glass(p, Shape.TUK_SCREEN, c);
        // Its roof is of cloth, darker than the metal of the others.
        int edge = mix(c.lower, c.dark, 0.5f);
        p.fill(Shape.TUK_ROOF, Fade.across(Shape.TUK_ROOF, new int[]{edge, c.lower, mix(c.lower, c.upper, 0.75f), c.lower, edge},
                0, 0.18f, 0.5f, 0.82f, 1));
        p.stroke(Shape.TUK_SEAMS, part(c.dark, 0.6f), 2.2f);
        p.stroke(Shape.TUK_ROOF_FRONT, c.shine, 2.6f);
        p.fill(Shape.TUK_REAR_LAMPS, c.dark);
    }

    private static void rider(Pen p, Shape arms, Coat.Colors c) {
        p.stroke(Shape.RIDER_LEGS, c.lower, 9);
        p.stroke(arms, mix(c.lower, c.upper, 0.6f), 7.6f);
        p.fill(Shape.RIDER_BACK, Fade.down(Shape.RIDER_BACK, new int[]{c.shine, c.upper, c.lower}, 0, 0.6f, 1));
        p.stroke(Shape.RIDER_BACK, part(c.dark, 0.6f), 1.4f);
    }

    static void motorcycle(Pen p, Coat.Colors c) {
        p.fill(Shape.MOTO_WHEELS, TYRE);
        p.stroke(Shape.MOTO_WHEELS, c.upper, 2.4f);
        p.stroke(Shape.MOTO_SPOKES, c.lower, 2);
        p.fill(Shape.MOTO_NOSE, Fade.down(Shape.MOTO_NOSE, new int[]{c.shine, c.lower}, 0, 1));
        p.fill(Shape.MOTO_SEAT, c.lower);
        p.fill(Shape.MOTO_REAR_LAMP, c.dark);
        p.stroke(Shape.MOTO_BAR, c.dark, 5);
        p.stroke(Shape.MOTO_GRIPS, c.shine, 5);
        p.circle(0, -37, 4.6f, c.lamp, 0);
        p.fill(Shape.MOTO_TANK, c.upper);
        rider(p, Shape.MOTO_ARMS, c);
        p.push(0, 1, 1, 0);
        p.fill(Shape.HELMET, Fade.round(-2.1f, -3.6f, 18.7f, new int[]{c.lamp, c.shine, c.lower}, 0, 0.55f, 1));
        p.stroke(Shape.HELMET, c.glass, 2);
        p.pop();
        p.fill(Shape.HELMET_GLASS, c.glass);
        p.stroke(Shape.HELMET_LINE, part(c.lower, 0.6f), 1.6f);
    }

    static void bicycle(Pen p, Coat.Colors c) {
        p.stroke(Shape.CYCLE_WHEELS, TYRE, 6.4f);
        p.stroke(Shape.CYCLE_WHEELS, c.upper, 3);
        p.stroke(Shape.CYCLE_FRAME, c.upper, 3.6f);
        p.stroke(Shape.CYCLE_BAR, c.shine, 4);
        p.stroke(Shape.CYCLE_PEDALS, c.lower, 4.4f);
        p.push(0, 1, 0.86f, 0);
        rider(p, Shape.CYCLE_ARMS, c);
        p.pop();
        p.circle(0, 0, 8.6f, c.glass, 0);
        p.circle(0, 0, 8.6f, c.upper, 1.2f);
        p.stroke(Shape.CYCLE_HELMET_LINE, c.mirror, 2);
    }

    /** One calm form: that it is a vehicle, and nothing more. */
    static void form(Pen p, Shape s, Shape top, Coat.Colors c) {
        p.fill(s, body(s, c, mix(c.shine, c.upper, 0.5f)));
        ends(p, s, 0.22f, 0.1f, 0.9f, 0.34f);
        rim(p, s, c);
        p.push(0, 3, 1, 0);
        p.soft(top, part(BLACK, 0.35f), 0, 2);
        p.pop();
        p.fill(top, Fade.down(top, new int[]{mix(c.upper, c.shine, 0.7f), mix(c.upper, c.lower, 0.3f)}, 0, 1));
        p.stroke(top, part(c.lamp, 0.28f), 1.4f);
    }

    static void train(Pen p, Coat.Colors c) {
        body(p, Shape.TRAIN_BODY, c, 0.25f, 0.06f, 0.97f, 0.4f);
        glass(p, Shape.TRAIN_GLASS, c);
    }

    // --- Who lives

    private static void feet(Pen p, float rx, float ry, Coat.Colors c) {
        p.oval(0, 0, rx, ry, part(c.shine, 0.13f), 0);
        p.oval(0, 0, rx, ry, part(c.shine, 0.5f), 1.6f);
    }

    private static Fade coat(Shape s, Coat.Colors c) {
        return Fade.down(s, new int[]{c.shine, c.upper, c.lower}, 0, 0.7f, 1);
    }

    static void person(Pen p, Coat.Colors c) {
        feet(p, 25, 10, c);
        p.push(0, -44, 1.62f, 0);
        p.stroke(Shape.PERSON_FAR_LEG, c.lower, 5.8f);
        p.stroke(Shape.PERSON_FAR_ARM, c.lower, 4.3f);
        p.stroke(Shape.PERSON_LEG, mix(c.upper, c.lower, 0.2f), 6.2f);
        p.fill(Shape.PERSON_BODY, Fade.slant(Shape.PERSON_BODY, new int[]{c.shine, c.upper, mix(c.upper, c.lower, 0.5f)}, 0, 0.6f, 1));
        p.stroke(Shape.PERSON_ARM, c.shine, 4.6f);
        p.fill(Shape.PERSON_NECK, c.upper);
        p.fill(Shape.PERSON_HEAD, Fade.down(Shape.PERSON_HEAD, new int[]{c.lamp, c.upper}, 0, 1));
        p.pop();
    }

    static void dog(Pen p, Coat.Colors c) {
        feet(p, 27, 9, c);
        p.push(0, -1, 1, 0);
        p.stroke(Shape.DOG_FAR_LEGS, c.lower, 5);
        p.stroke(Shape.DOG_LEGS, c.upper, 5.4f);
        p.fill(Shape.DOG_BODY, coat(Shape.DOG_BODY, c));
        p.stroke(Shape.DOG_TAIL, c.upper, 4.4f);
        p.fill(Shape.DOG_EAR, c.lower);
        p.circle(27, -39.5f, 1.3f, c.glass, 0);
        p.pop();
    }

    static void cow(Pen p, Coat.Colors c) {
        feet(p, 46, 12, c);
        p.stroke(Shape.COW_FAR_LEGS, c.lower, 7);
        p.stroke(Shape.COW_LEGS, c.upper, 7.4f);
        p.fill(Shape.COW_BODY, coat(Shape.COW_BODY, c));
        p.stroke(Shape.COW_TAIL, c.upper, 3.4f);
        p.fill(Shape.COW_HORNS, c.shine);
        p.fill(Shape.COW_SPOT, part(c.lower, 0.55f));
        p.circle(50, -61, 1.7f, c.glass, 0);
    }

    /** From above, because nothing else looks like it from there. */
    static void elephant(Pen p, Coat.Colors c) {
        p.stroke(Shape.ELEPHANT_TRUNK, c.lower, 8);
        p.stroke(Shape.ANIMAL_LEGS, c.lower, 8);
        p.fill(Shape.ELEPHANT_EARS, c.lower);
        p.fill(Shape.ANIMAL_BODY, coat(Shape.ANIMAL_BODY, c));
        p.fill(Shape.ANIMAL_HEAD, c.upper);
    }

    // --- What has no name

    static void stone(Pen p, Coat.Colors c) {
        p.fill(Shape.STONE, Fade.down(Shape.STONE, new int[]{c.upper, c.lower}, 0, 1));
        rim(p, Shape.STONE, c);
        float light = 0.35f;
        for (float k = 0.72f; k > 0.1f; k -= 0.26f) {
            p.push(-3 * (1 - k), -7 * (1 - k), k, 0);
            p.fill(Shape.STONE, mix(c.upper, c.shine, light));
            p.stroke(Shape.STONE, c.lower, 1.4f / k);
            p.pop();
            light += 0.3f;
        }
    }

    static void moved(Pen p, Coat.Colors c) {
        p.stroke(Shape.MOVED_LINES, c.shine, 6);
        p.fill(Shape.MOVED_SPOT, c.upper);
        p.stroke(Shape.MOVED_QUESTION, c.glass, 7);
        p.fill(Shape.MOVED_POINT, c.glass);
    }
}
