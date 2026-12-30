/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.car;

import com.hadesvault.radar.core.source.Place;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Where the driver is about to go, so which views the detector should look at most often now. It is only a hint for the order:
 * no view may be forgotten because of it, no warning gets weaker, and it never says that a side is clear. Does not change.
 */
public final class Attention {
    /** So often an urgent view should be looked at, if the player is fast enough. */
    public static final long URGENT_MS = 250;
    public static final Attention NONE = new Attention(EnumSet.noneOf(Place.class));

    private final Set<Place> urgent;

    private Attention(Set<Place> urgent) {
        this.urgent = Collections.unmodifiableSet(urgent);
    }

    /** As long as the side of the signal is not known, both sides are urgent. */
    public static Attention of(Turn turn, boolean reversing) {
        if (turn == Turn.NONE && !reversing) return NONE;
        EnumSet<Place> out = EnumSet.noneOf(Place.class);
        if (reversing) out.add(Place.REAR);
        if (turn == Turn.LEFT || turn == Turn.ON) out.add(Place.LEFT);
        if (turn == Turn.RIGHT || turn == Turn.ON) out.add(Place.RIGHT);
        return new Attention(out);
    }

    public boolean urgent(Place p) {
        return urgent.contains(p);
    }

    public Set<Place> urgent() {
        return urgent;
    }

    /**
     * The one view that matters most: the rear while reversing, else the side of the signal. Null when there is none, also while
     * nobody knows the side.
     */
    public Place first() {
        if (urgent(Place.REAR)) return Place.REAR;
        return urgent.size() == 1 ? urgent.iterator().next() : null;
    }

    /**
     * For the plan of the detector: the wanted time between two looks at a view.
     *
     * @param usual without any hint
     */
    public long wanted(Place p, long usual) {
        return urgent(p) ? Math.min(usual, URGENT_MS) : usual;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Attention && ((Attention) o).urgent.equals(urgent);
    }

    @Override
    public int hashCode() {
        return urgent.hashCode();
    }

    @Override
    public String toString() {
        return urgent.toString();
    }
}
