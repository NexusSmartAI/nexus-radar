/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

/**
 * All colours of the drawing of the car, so that another look changes this file only. At rest all is blue and grey; the colours
 * of an alert come from Marks. See FigureTest for the contrast of each.
 */
final class Palette {
    static final int GROUND = 0xFF0B1015;
    static final int TEXT = 0xFFF1F5F8;
    static final int DIM = 0xFFB9C6D2;
    static final int PLATE = 0xE6141B22;

    /** Of the own car, the only warm colour of the drawing. */
    static final int OWN = 0xFFF6EAD8;
    static final int OWN_GLASS = 0xFF2A2722, WHEEL = 0xFF000000, FRONT_LIGHTS = 0xFFFFFFFF, REAR_LIGHTS = 0xFF8C7F6E;

    // The others: calm, light and cool on the dark ground.
    static final int PEOPLE = 0xFFF3F6F8;
    static final int BODY = 0xFFB4C3D0;
    static final int GREY = 0xFF7E8D9B;
    static final int GLASS = 0xFF16202A;
    static final int COAT = 0xFFD8D3C8;
    static final int COAT_DARK = 0xFFA39C8E;
    static final int ARROW = 0xFFF1F5F8;
    /**
     * How bright a figure is: in the next lane, farther aside, and at the least. In the own lane it is 1. Unsure is as bright as
     * the next lane, because a thing often changes between both.
     */
    static final float NEXT_LANE = 0.8f, ASIDE = 0.55f, UNSURE = 0.8f, PALEST = 0.4f, ARROW_PALEST = 0.7f;
    /**
     * For the symbols on a small surface: from their light alone a blue-grey, like that of the figures. In their own colours an
     * orange bus or a red motorcycle would look like an alert. Four rows for red, green, blue and alpha, as Android wants it.
     */
    static final float[] CALM = {
            0.13f, 0.44f, 0.05f, 0, 60,
            0.14f, 0.46f, 0.05f, 0, 66,
            0.14f, 0.47f, 0.05f, 0, 76,
            0, 0, 0, 1, 0};

    /** Outlines of what is not watched, and its hatching. */
    static final int OFF = 0xFF7C8D9D, HATCH = 0x997C8D9D;
    static final int LANE = 0xFF33414E;
    static final int LENS = 0xFFA9C0D4;
    /** The light of a watched side, the same for all four: near the lens and at the far side. And of all sides while Radar rests. */
    static final int NEAR = 0xCC4F6E8A, FAR = 0x2E4F6E8A, STILL = 0x264F6E8A;
    /** With places in metres: the own lane, its lines, and the light of the watched sides, which lies over it. */
    static final int ROAD = 0xFF2B3C4C, ROAD_LINE = 0xFF7B8FA2, NEAR_ROAD = 0x4A4F6E8A, FAR_ROAD = 0x1C4F6E8A;
    /** How strong the light of a side with an alert is. Without a colour. */
    static final int ALERT_NEAR = 0x80000000, WARNING_FAR = 0x26000000, DANGER_FAR = 0x40000000;
    /** Under a thing whose lane is not clear, over all the ground where it can be. */
    static final int DOUBT = 0x3DC3D2DF;

    private Palette() {
    }
}
