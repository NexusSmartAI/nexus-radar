/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.Track;
import com.hadesvault.radar.core.source.Place;

/**
 * How important a thing is whose place in metres is known, see {@link Track#gap}. In a queue vehicles stand close on all sides, and
 * a warning about each of them says nothing. So what the picture says is lowered, but only for a vehicle that the picture itself
 * shows not to come nearer: a place in metres can be wrong, and a speed even more. For persons and two-wheelers it is never lowered.
 */
final class InMetres {
    /** Sides of the picture of one view. */
    private static final float WIDE = 16, HIGH = 9;

    private InMetres() {
    }

    /**
     * @param old    what the picture alone says, see {@link AlertRules}
     * @param memory what was seen before
     * @return the level that counts
     */
    static AlertLevel level(Track t, AlertLevel old, Sight s, TrackMemory memory) {
        TrackMemory.Entry m = memory.of(s.source.id, t, s.keepMs);
        // With an unknown speed, in a car park and backwards everything near counts.
        if (!t.confirmed || !t.kind.moves() || !s.motion.known() || s.motion.choice != Motion.Choice.NONE || s.backwards) return old;
        boolean calm = calm(t, s, memory, m);
        if (Float.isNaN(t.gap)) {
            // Not seen by this look: a place that is only calculated neither starts nor ends an alert.
            return !m.judged(t) ? old : t.kind.vulnerable ? higher(old, m.level) : m.level;
        }
        boolean standing = !s.motion.moving();
        // It has just been seen to move, and nobody knows yet how fast.
        boolean known = !Float.isNaN(t.reach);
        boolean lower = calm && known && (standing || t.gap >= Thresholds.TOUCHES_M);
        return m.judge(t, higher(lower ? AlertLevel.NONE : old, touches(t, standing)));
    }

    /** The picture shows that it is a vehicle which does not come nearer. */
    private static boolean calm(Track t, Sight s, TrackMemory memory, TrackMemory.Entry m) {
        if (t.kind.group != Kind.Group.VEHICLE || t.kind.vulnerable || t.unprotected) return false;
        if (goesPast(t, s)) return !comesIn(t, s, m) && !(t.gap < Thresholds.NEW_M && narrow(t, s));
        if (!t.grows) return stands(t, s, memory);
        // The growth is smoothed, so what cuts in shows only a part of it at first.
        if (t.growth >= Thresholds.SOME_GROWTH && soonThere(t, s)) return false;
        return t.growth < Thresholds.SLOW_GROWTH && !comesIn(t, s, m);
    }

    /**
     * One look does not show a growth. Then it is enough when it does not touch, the own car does not reach it soon, it cannot be a
     * two-wheeler that rides past, and it is not the next picture of something that has come nearer too fast to be followed.
     */
    private static boolean stands(Track t, Sight s, TrackMemory memory) {
        if (t.gap < Thresholds.NEW_M || t.gap < Thresholds.NEW_NARROW_M && s.motion.moving() && narrow(t, s)) return false;
        if (soonThere(t, s)) return false;
        return !(memory.grown(s.source.id, t, s.objects) >= Thresholds.SLOW_GROWTH);
    }

    /**
     * Faster than in a queue all that drives or stands in the next lane gets bigger and is beside the car a moment later. About that one
     * would hear all the time, so only its place and its way count there. But one that is very near and narrow can be a two-wheeler.
     */
    private static boolean goesPast(Track t, Sight s) {
        return s.motion.kmh > Thresholds.SLOW_MAX && !t.inWay;
    }

    /** By the form of its box it can be a two-wheeler. Cars seen from the front can too; they keep their alert for one look. */
    private static boolean narrow(Track t, Sight s) {
        boolean ends = s.source.place == Place.FRONT || s.source.place == Place.REAR;
        return t.width() * WIDE / HIGH < (ends ? Thresholds.NARROW : Thresholds.NARROW_SIDE) * t.height();
    }

    /** It is in the way, and the own car would be there in a moment. */
    private static boolean soonThere(Track t, Sight s) {
        return t.inWay && s.source.place == Place.FRONT && t.gap < s.motion.kmh / 3.6f * Thresholds.TOUCH_S;
    }

    /** Before and behind the car: from the side into the way. Somebody on foot who is taken for a vehicle does not get bigger then. */
    private static boolean comesIn(Track t, Sight s, TrackMemory.Entry m) {
        if (s.source.place != Place.FRONT && s.source.place != Place.REAR) return false;
        float middle = (t.left + t.right) / 2 - s.source.zone().center;
        return (middle < 0 ? m.speed() : -m.speed()) >= Thresholds.CROSS_MIN_SPEED;
    }

    /** By the places and speeds in metres. This only adds to what the picture says. */
    private static AlertLevel touches(Track t, boolean standing) {
        boolean vulnerable = t.kind.vulnerable || t.unprotected;
        // The place of a vehicle can jump by metres when two are mixed up. One that is so near and so fast also gets bigger.
        if (t.reach < Thresholds.TOUCH_NOW_S && t.brake >= Thresholds.TOUCH_BRAKE_NOW && (vulnerable || t.growth >= Thresholds.SLOW_GROWTH)) {
            return AlertLevel.DANGER;
        }
        if (!vulnerable) {
            return t.reach < Thresholds.TOUCH_S && t.brake >= Thresholds.TOUCH_BRAKE ? AlertLevel.WARNING : AlertLevel.NONE;
        }
        if (t.reach < Thresholds.TOUCH_VULNERABLE_S && t.brake >= Thresholds.TOUCH_BRAKE / 2) return AlertLevel.WARNING;
        if (t.gap >= (t.inWay || !standing ? Thresholds.NEAR_IN_WAY_M : Thresholds.NEAR_BESIDE_M)) return AlertLevel.NONE;
        // Two-wheelers stand beside and before every waiting car.
        return standing && !(t.inWay && t.kind == Kind.PERSON) ? AlertLevel.NOTICE : AlertLevel.WARNING;
    }

    private static AlertLevel higher(AlertLevel a, AlertLevel b) {
        return a.compareTo(b) >= 0 ? a : b;
    }
}
