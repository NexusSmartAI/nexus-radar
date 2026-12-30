/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.SourceConfig;

import java.util.List;

/**
 * Which picture stands large on the live page. By itself it follows the car: rear while reversing, else front.
 * The turn signal changes nothing, because nobody knows its side. What the driver has tapped wins for a while, or for good when "by itself" is off.
 */
final class ViewChooser {
    /** So long a tap wins over the car. */
    static final long TAP_MS = 20_000;
    /** A gear lever passes other gears: the view does not jump with them. */
    static final long HOLD_MS = 1500;
    private static final long NEVER = Long.MIN_VALUE / 2;

    private boolean byItself;
    private String id;
    private long tappedMs = NEVER;
    private Place wish;
    private long wishMs = NEVER;

    ViewChooser(boolean byItself) {
        this.byItself = byItself;
    }

    boolean byItself() {
        return byItself;
    }

    /** Switched on it follows the car at once; switched off it stays with the present picture. */
    void byItself(boolean on) {
        byItself = on;
        tappedMs = NEVER;
    }

    void tap(String sourceId, long now) {
        id = sourceId;
        tappedMs = now;
    }

    /**
     * @param wanted  the view that the car asks for now, or null
     * @param sources in the order of the page
     * @return the source to show, or null when there is none
     */
    String shown(long now, Place wanted, List<SourceConfig> sources) {
        if (wanted != null) {
            wish = wanted;
            wishMs = now;
        } else if (now - wishMs > HOLD_MS) {
            wish = null;
        }
        boolean known = false;
        for (SourceConfig c : sources) known |= c.id.equals(id);
        if (known && (!byItself || now - tappedMs < TAP_MS)) return id;
        String found = byItself && wish != null ? first(wish, sources) : null;
        if (found == null) found = first(Place.FRONT, sources);
        if (found == null && known) found = id;
        if (found == null && !sources.isEmpty()) found = sources.get(0).id;
        id = found;
        return found;
    }

    private static String first(Place place, List<SourceConfig> sources) {
        for (SourceConfig c : sources) if (c.place == place) return c.id;
        return null;
    }
}
