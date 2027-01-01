/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Place;

/**
 * How the colours of an alert come and go. It begins with so much light that nobody misses it, and is whole after a moment, so that
 * nothing flashes; from careful to danger it goes faster. When it ends it fades away. Nothing here blinks, and no alert waits for it:
 * this is only the drawing. No Android classes, and no new memory.
 */
final class Light {
    private static final long COMES_MS = 300, RISES_MS = 150, GOES_MS = 400;
    /** So much of it is there at once. */
    private static final float AT_ONCE = 0.4f;
    /** A thing of the alert is drawn so much bigger, where it is a sign. */
    private static final float BIGGER = 0.2f, BIGGEST = 0.42f;

    /** Of amber and of red, 0 to 1. */
    float careful, danger;
    /** How far all others step back. */
    float others;
    /** How much bigger the sign of the thing is, as a share. */
    float bigger;
    /** What the alert is about: its figure and its sides. Stay until the light is gone. */
    String source = "";
    int id;
    boolean thing;
    final boolean[] sides = new boolean[CarState.SIDES.length];
    /** The alert is over. */
    boolean ended = true;
    boolean moving;

    private int level;
    private boolean rose;
    private long sinceMs;
    private float from, fromBigger;
    private boolean began;
    private int endedLevel;

    /** @param urgent the thing that it is about, null when it has no place */
    void update(CarState state, Things.Thing urgent, long now) {
        AlertLevel worst = state.level();
        int to = worst == AlertLevel.DANGER ? 2 : worst == AlertLevel.WARNING ? 1 : 0;
        // What was there at the first drawing began long ago.
        long began = this.began ? now : now - COMES_MS;
        this.began = true;
        if (to != level) {
            rose = level == 1 && to == 2;
            if (to == 0) {
                endedLevel = level;
                from = Math.max(careful, danger);
                fromBigger = bigger;
            } else if (level == 2) {
                // The first moment of a weaker one is over already.
                began -= COMES_MS;
            }
            level = to;
            sinceMs = began;
        }
        ended = level == 0;
        if (!ended) {
            thing = urgent != null;
            if (thing) {
                source = urgent.source;
                id = urgent.id;
            }
            for (Place p : CarState.SIDES) sides[p.ordinal()] = state.level(p).compareTo(AlertLevel.WARNING) >= 0;
        }
        float age = Math.max(0, now - sinceMs);
        if (ended) {
            float left = from * (1 - soft(age / GOES_MS));
            careful = endedLevel == 1 ? left : 0;
            danger = endedLevel == 2 ? left : 0;
            others = left;
            bigger = fromBigger * left;
            moving = left > 0;
            thing &= moving;
            return;
        }
        float in = 1 - (float) Math.pow(1 - Math.min(1, age / COMES_MS), 3);
        if (rose) {
            danger = AT_ONCE + (1 - AT_ONCE) * soft(age / RISES_MS);
            careful = age < RISES_MS ? 1 : 0;
            bigger = BIGGER + (BIGGEST - BIGGER) * in;
            others = 1;
        } else {
            float now1 = AT_ONCE + (1 - AT_ONCE) * in;
            careful = level == 1 ? now1 : 0;
            danger = level == 2 ? now1 : 0;
            bigger = (level == 2 ? BIGGEST : BIGGER) * in;
            others = in;
        }
        moving = age < COMES_MS;
    }

    /** The stronger one of both. */
    float any() {
        return Math.max(careful, danger);
    }

    boolean about(Things.Thing t) {
        return thing && t.id == id && t.source.equals(source);
    }

    static float soft(float v) {
        float x = Math.max(0, Math.min(1, v));
        return x * x * (3 - 2 * x);
    }
}
