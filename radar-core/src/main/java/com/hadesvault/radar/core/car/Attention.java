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
    public static final Attention NONE = new Attention(EnumSet.noneOf(Place.class));

    private final Set<Place> urgent;

    private Attention(Set<Place> urgent) {
        this.urgent = Collections.unmodifiableSet(urgent);
    }

    /** The signal says only that it is on, so both sides are urgent then. */
    public static Attention of(boolean signal, boolean reversing) {
        if (!signal && !reversing) return NONE;
        EnumSet<Place> out = EnumSet.noneOf(Place.class);
        if (reversing) out.add(Place.REAR);
        if (signal) {
            out.add(Place.LEFT);
            out.add(Place.RIGHT);
        }
        return new Attention(out);
    }

    public boolean urgent(Place p) {
        return urgent.contains(p);
    }

    public Set<Place> urgent() {
        return urgent;
    }

    /** The turn signal is on. */
    public boolean signal() {
        return urgent(Place.LEFT);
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
