/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import com.hadesvault.radar.core.detect.Kind;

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
    /** Usual sides of such a thing in metres, not measured. */
    public float wide, along;
    /** Its front in degrees to the right of the front of the own car, NaN when not known. */
    public float heading;
    public Lane lane;
    public Way way;
    /** Its place is good enough to be drawn there. Else only the direction and a rough "near" or "far" are known. */
    public boolean exact;
    /** It can be in the own lane. True for all that is there, and in doubt. */
    public boolean ownPossible;
    /** Seen twice, or near and sure: only then an alert may be about it. */
    public boolean confirmed;
    public State state;
    /** Time since the last picture in which it was seen or followed. */
    public int ageMs;
}
