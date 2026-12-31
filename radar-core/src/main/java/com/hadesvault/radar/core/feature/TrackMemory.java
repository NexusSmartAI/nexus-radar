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
    /** After a longer time a box says nothing about one that was there before. */
    private static final long GROWN_MS = 2500;

    static final class Entry {
        private int id;
        private long lastMs = NOT;
        private float left;
        private float right;
        private float area;
        /** Sideways speed of the two sides in picture widths per second; to the right is positive. */
        float leftSpeed;
        float rightSpeed;
        private long sinceMs = NOT;
        /** What was decided about it, and at which look. */
        AlertLevel level = AlertLevel.NONE;
        private long judgedMs = NOT;

        private void begin(Track t) {
            id = t.id;
            leftSpeed = rightSpeed = 0;
            sinceMs = judgedMs = NOT;
            place(t);
        }

        private void place(Track t) {
            left = t.left;
            right = t.right;
            area = t.width() * t.height();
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

        AlertLevel judge(Track t, AlertLevel level) {
            judgedMs = t.lastMs;
            return this.level = level;
        }

        /** Nothing new was seen of it since {@link #judge}. */
        boolean judged(Track t) {
            return judgedMs == t.lastMs;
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

    /**
     * What comes fast is so much bigger at the next look that the tracker takes it for something new.
     *
     * @return how fast it has grown, as in {@link Track#growth}, if it is the next picture of something that is not followed any
     *         more; the highest of all such speeds, and NaN without one
     */
    float grown(String source, Track t, Tracker now) {
        float most = Float.NaN;
        for (Entry e : sources.get(source)) {
            long gap = t.lastMs - e.lastMs;
            if (e.lastMs == NOT || e.id == t.id || gap <= 0 || gap > GROWN_MS || followed(e.id, now)) continue;
            if (Math.abs(e.left + e.right - t.left - t.right) > t.width()) continue;
            float speed = 500f / gap * (float) Math.log(t.width() * t.height() / Math.max(1e-6f, e.area));
            if (!(speed <= most)) most = speed;
        }
        return most;
    }

    private static boolean followed(int id, Tracker now) {
        for (int i = 0; i < now.count; i++) if (now.tracks[i].id == id) return now.tracks[i].matched;
        return false;
    }

    void reset(String source) {
        sources.remove(source);
    }
}
