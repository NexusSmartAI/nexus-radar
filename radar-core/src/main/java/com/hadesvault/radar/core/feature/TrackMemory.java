/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.detect.Track;
import com.hadesvault.radar.core.detect.Tracker;

import java.util.HashMap;
import java.util.Map;

/** What a feature remembers about followed objects: how their sides move, and how long something is true. */
final class TrackMemory {
    private static final long NOT = Long.MIN_VALUE;
    private static final float SMOOTH_S = 0.3f;

    static final class Entry {
        private int id;
        private long lastMs = NOT;
        private float left;
        private float right;
        /** Sideways speed of the two sides in picture widths per second; to the right is positive. */
        float leftSpeed;
        float rightSpeed;
        private long sinceMs = NOT;

        private void begin(Track t) {
            id = t.id;
            leftSpeed = rightSpeed = 0;
            sinceMs = NOT;
            place(t);
        }

        private void place(Track t) {
            left = t.left;
            right = t.right;
            lastMs = t.lastMs;
        }

        private void follow(Track t) {
            if (t.lastMs == lastMs) return; // Not seen in this picture; that is no standstill.
            float dt = (t.lastMs - lastMs) / 1000f;
            float part = 1 - (float) Math.exp(-dt / SMOOTH_S);
            leftSpeed += ((t.left - left) / dt - leftSpeed) * part;
            rightSpeed += ((t.right - right) / dt - rightSpeed) * part;
            place(t);
        }

        float speed() {
            return (leftSpeed + rightSpeed) / 2;
        }

        /** Whether the condition was true in all looks for at least this time. Never true at the first look. */
        boolean lasts(boolean condition, long now, long ms) {
            if (!condition) {
                sinceMs = NOT;
                return false;
            }
            if (sinceMs == NOT) {
                sinceMs = now;
                return false;
            }
            return now - sinceMs >= ms;
        }
    }

    private final Map<String, Entry[]> sources = new HashMap<>();

    /** @param keepMs see {@link Sight#keepMs}; after a longer gap than the tracker allows a speed would be guessed */
    Entry of(String source, Track t, long keepMs) {
        Entry[] all = sources.get(source);
        if (all == null) {
            all = new Entry[Tracker.MAX];
            for (int i = 0; i < all.length; i++) all[i] = new Entry();
            sources.put(source, all);
        }
        Entry oldest = all[0];
        for (Entry e : all) {
            if (e.id == t.id && e.lastMs != NOT) {
                if (t.lastMs < e.lastMs || t.lastMs - e.lastMs > Tracker.gapMs(keepMs)) e.begin(t);
                else e.follow(t);
                return e;
            }
            if (e.lastMs < oldest.lastMs) oldest = e;
        }
        oldest.begin(t);
        return oldest;
    }

    void reset(String source) {
        sources.remove(source);
    }
}
