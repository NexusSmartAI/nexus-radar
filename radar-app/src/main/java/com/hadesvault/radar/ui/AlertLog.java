/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import com.hadesvault.radar.core.feature.Alert;
import com.hadesvault.radar.core.feature.AlertLevel;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;

/** The last alerts that a visible Radar screen has shown. Only in memory. Free of Android. */
final class AlertLog {
    static final int MAX = 20;
    /** The same alert after a shorter gap is the same event. */
    static final long GAP_MS = 5000;

    static final class Entry {
        /** Clock time of the first moment. */
        final long at;
        final Alert alert;
        /** As it was shown at the highest level; the camera may have another place later. */
        String text;
        /** Highest level so far. */
        AlertLevel level;
        private long seen;

        private Entry(long at, Alert alert, String text, long seen) {
            this.at = at;
            this.alert = alert;
            this.text = text;
            this.level = alert.level;
            this.seen = seen;
        }
    }

    private final Deque<Entry> entries = new ArrayDeque<>();

    /** @param clock time of day. @param now time that never jumps. @return true when the list has changed */
    boolean add(Alert alert, String text, long clock, long now) {
        if (alert.level == AlertLevel.NONE) return false;
        for (Entry e : entries) {
            if (now - e.seen > GAP_MS || !same(e.alert, alert)) continue;
            e.seen = now;
            if (alert.level.compareTo(e.level) <= 0) return false;
            e.level = alert.level;
            e.text = text;
            return true;
        }
        entries.addFirst(new Entry(clock, alert, text, now));
        if (entries.size() > MAX) entries.removeLast();
        return true;
    }

    /** The newest first. */
    Collection<Entry> entries() {
        return entries;
    }

    private static boolean same(Alert a, Alert b) {
        return a.feature == b.feature && a.kind == b.kind && String.valueOf(a.sourceId).equals(b.sourceId);
    }
}
