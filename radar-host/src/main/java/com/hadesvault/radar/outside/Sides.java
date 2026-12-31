/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import com.hadesvault.radar.Watch;
import com.hadesvault.radar.Watched;
import com.hadesvault.radar.client.RadarContract;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.source.Place;

/**
 * Which sides of the car are watched, in the numbers of RadarContract. It comes from Watched, as the car in Radar's own picture
 * does, so that the launcher never shows something else. No Android classes.
 */
final class Sides {
    /** Radar does not run, or has no camera open yet: its own picture says nothing about the sides then. */
    static final Sides UNKNOWN = new Sides(0, 0, 0, 0);

    final int front;
    final int rear;
    final int left;
    final int right;

    private Sides(int front, int rear, int left, int right) {
        this.front = front;
        this.rear = rear;
        this.left = left;
        this.right = right;
    }

    static Sides of(RadarState s) {
        return !s.running || s.settingUp || s.sources.isEmpty() ? UNKNOWN : of(Watched.of(s));
    }

    static Sides of(Watched w) {
        return new Sides(number(w.side(Place.FRONT)), number(w.side(Place.REAR)), number(w.side(Place.LEFT)),
                number(w.side(Place.RIGHT)));
    }

    private static int number(Watch w) {
        switch (w) {
            case STARTING: return RadarContract.WATCH_STARTING;
            case PARTLY: return RadarContract.WATCH_PARTLY;
            case YES: return RadarContract.WATCH_YES;
            default: return RadarContract.WATCH_NOT;
        }
    }

    boolean known() {
        return !equals(UNKNOWN);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Sides)) return false;
        Sides s = (Sides) o;
        return front == s.front && rear == s.rear && left == s.left && right == s.right;
    }

    @Override
    public int hashCode() {
        return ((front * 5 + rear) * 5 + left) * 5 + right;
    }

    @Override
    public String toString() {
        return front + "," + rear + "," + left + "," + right;
    }
}
