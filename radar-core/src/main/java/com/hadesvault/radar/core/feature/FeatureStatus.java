/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.source.Place;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/** What the user sees about one feature. Does not change. */
public final class FeatureStatus {
    public enum State { WORKING, NEEDS_SETUP, NOT_POSSIBLE, STOPPED }

    public final State state;
    public final Reason reason;
    /** Only with WORKING: chosen views with a picture that the feature can use now. */
    public final Set<Place> watched;
    /** Only with WORKING: chosen views where at least one source is not watched now. Not empty: it works only partly. */
    public final Set<Place> missing;

    public FeatureStatus(State state, Reason reason) {
        this(state, reason, EnumSet.noneOf(Place.class), EnumSet.noneOf(Place.class));
    }

    /** @param watched and missing belong to this object from now on */
    public FeatureStatus(State state, Reason reason, EnumSet<Place> watched, EnumSet<Place> missing) {
        this.state = state;
        this.reason = reason;
        this.watched = Collections.unmodifiableSet(watched);
        this.missing = Collections.unmodifiableSet(missing);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof FeatureStatus)) return false;
        FeatureStatus s = (FeatureStatus) o;
        return state == s.state && reason == s.reason && watched.equals(s.watched) && missing.equals(s.missing);
    }

    @Override
    public int hashCode() {
        return Objects.hash(state, reason, watched, missing);
    }

    @Override
    public String toString() {
        return state + "/" + reason + (missing.isEmpty() ? "" : " only " + watched + " not " + missing);
    }
}
