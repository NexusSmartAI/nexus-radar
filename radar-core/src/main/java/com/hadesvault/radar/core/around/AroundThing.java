/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.source.Place;

/** One thing around the car, for a drawing. Reused by {@link Around#read}. */
public final class AroundThing {
    /** How it is known at this moment. */
    public enum State {
        /** The detector has found it in the last look at it, or its picture was followed since then. */
        SEEN,
        /** Not seen for a moment and carried on with its own speed. Never the reason for an alert. */
        CARRIED
    }

    /** Stays the same while the thing goes from one camera to the next. */
    public int id;
    public Kind kind;
    /** Its middle, in metres from the middle of the own car: to the right, and ahead. */
    public float x, y;
    /** So far to the right of the own way, which can be a bend: for a drawing in which the road is straight. */
    public float aside;
    /** Sides of it in metres: the usual ones of its kind and form, not measured. They grow smoothly, away from the end that is known. */
    public float wide, along;
    /**
     * That end of a long vehicle has never been seen, so nobody knows how far it goes on there: a drawing lets it fade. The front is
     * the end ahead as the own car looks, and the rear the end behind, whichever way the thing itself drives.
     */
    public boolean openFront, openRear;
    /** Its front in degrees to the right of the front of the own car, NaN when not known. */
    public float heading;
    /** How fast it moves over the ground, in metres a second; NaN when nothing proves that it moves. */
    public float speed = Float.NaN;
    /** How fast it moves against the own car, in metres a second to the right and ahead, as its place goes on until the next look. */
    public float vx, vy;
    /** It drives across the own way while the own car stands; {@link #heading} says to which side. */
    public boolean across;
    public Lane lane;
    public Way way;
    /** Its place is good enough to be drawn there. Else only the direction and a rough "near" or "far" are known. */
    public boolean exact;
    /** The usual error of its place in metres, aside and along, in steps of half a metre so that a drawing stays calm. */
    public float errorAside, errorAlong;
    /** It can be in the own lane. True for all that is there, and in doubt. */
    public boolean ownPossible;
    /** Seen twice, or near and sure: only then an alert may be about it. */
    public boolean confirmed;
    public State state;
    /** It stands, as far as the pictures tell it, so a drawing moves it slowly. */
    public boolean calm;
    /** Time since the last picture in which it was seen or followed. */
    public int ageMs;
    /** Numbers of its boxes in the trackers of the single cameras, {@link Body#MARKS} for each place, 0 for none. */
    final int[] marks = new int[Place.values().length * Body.MARKS];

    /** For made-up things of an example; {@link Around} fills them itself. */
    public void mark(Place view, int track) {
        marks[view.ordinal() * Body.MARKS] = track;
    }

    /** These boxes belong to it too, as far as there is room. */
    void also(int[] more) {
        for (int i = 0; i < more.length; i++) {
            if (more[i] == 0) continue;
            int first = i - i % Body.MARKS;
            for (int k = first; k < first + Body.MARKS; k++) {
                if (marks[k] == more[i]) break;
                if (marks[k] != 0) continue;
                marks[k] = more[i];
                break;
            }
        }
    }

    /** With the usual size of this kind. */
    public void kind(Kind k) {
        kind = k;
        wide = Sizes.wide(k);
        along = Sizes.along(k);
    }

    /**
     * How strongly to draw it, 1 to 0.35: it fades while nobody sees it, slowly while a picture still follows its box. Not before
     * the usual time between two looks has passed, or everything would blink.
     */
    public float strength() {
        float part = state == State.CARRIED ? (ageMs - 700) / 800f : (ageMs - 1000) / 4000f;
        return Math.max(0.35f, Math.min(1, 1 - 0.65f * part));
    }

    /** Whether the box with this number in the tracker of that view belongs to it, so that it is drawn only once. */
    public boolean marked(Place view, int track) {
        for (int i = view.ordinal() * Body.MARKS, k = 0; k < Body.MARKS; k++) if (marks[i + k] == track) return true;
        return false;
    }
}
