/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.Track;
import com.hadesvault.radar.core.detect.Tracker;
import com.hadesvault.radar.core.feature.AlertLevel;

/** The objects on the last picture of one source, the most urgent first. The worker writes it; other threads read it with {@link #copyTo}. */
public final class Scene {
    /** What the detector has not seen for so long is shown nowhere, although its box still moves with the picture. */
    static final long UNSEEN_MS = Engine.MAX_RESULT_MS;
    /** From this age of the last look that saw a thing on its box gets paler, up to {@link #UNSEEN_MS}. */
    static final long PALE_MS = 1000;
    private static final float PALEST = 0.35f;
    public int count;
    public final Kind[] kinds = new Kind[Tracker.MAX];
    /** The same object keeps its number from picture to picture, for each source on its own. */
    public final int[] ids = new int[Tracker.MAX];
    public final AlertLevel[] levels = new AlertLevel[Tracker.MAX];
    /** Left, top, right, bottom for each object, as shares of the picture. */
    public final float[] boxes = new float[Tracker.MAX * 4];

    /** When the picture came in which the detector has last seen each object, on the clock of the engine; its place is newer, see {@link #placedMs}. */
    public final long[] seenMs = new long[Tracker.MAX];
    /** Time of the picture that the places of the objects belong to; 0 before the first. */
    public long placedMs;

    private long changes;

    private final Track[] order = new Track[Tracker.MAX];

    synchronized void fill(Tracker tracker, long takenMs) {
        int n = 0;
        for (int i = 0; i < tracker.count; i++) {
            Track t = tracker.tracks[i];
            // What has left its place and cannot be followed goes at once: its box would stand on an empty road.
            if (!t.shown || t.lost || takenMs - t.lastMs > UNSEEN_MS) continue;
            int at = n++;
            for (; at > 0 && moreUrgent(t, order[at - 1]); at--) order[at] = order[at - 1];
            order[at] = t;
        }
        placedMs = takenMs;
        boolean other = n != count;
        count = 0;
        for (int i = 0; i < n; i++) {
            Track t = order[i];
            int at = i * 4;
            other = other || ids[i] != t.id || kinds[i] != t.kind || levels[i] != t.level || boxes[at] != t.left
                    || boxes[at + 1] != t.top || boxes[at + 2] != t.right || boxes[at + 3] != t.bottom;
            kinds[count] = t.kind;
            ids[count] = t.id;
            levels[count] = t.level;
            seenMs[count] = t.lastMs;
            boxes[count * 4] = t.left;
            boxes[count * 4 + 1] = t.top;
            boxes[count * 4 + 2] = t.right;
            boxes[count * 4 + 3] = t.bottom;
            count++;
        }
        if (other) changes++;
    }

    /** Only the levels of the things in it have changed; the places stay. */
    synchronized void levels(Tracker tracker) {
        for (int i = 0; i < count; i++) {
            for (int k = 0; k < tracker.count; k++) {
                Track t = tracker.tracks[k];
                if (t.id != ids[i] || t.level == levels[i]) continue;
                levels[i] = t.level;
                changes++;
            }
        }
    }

    /** Grows with each change that can be seen. So a surface that is slow to draw can leave out a picture that would be the same. */
    public synchronized long changes() {
        return changes;
    }

    /** How strongly to draw this one, 0 to 1, by the time since the detector has last seen it. */
    public float strength(int i) {
        long age = placedMs - seenMs[i];
        return age <= PALE_MS ? 1 : Math.max(PALEST, 1 - (1 - PALEST) * (age - PALE_MS) / (UNSEEN_MS - PALE_MS));
    }

    /** With the same level the nearer one, as far as the size in the picture tells it. */
    private static boolean moreUrgent(Track a, Track b) {
        int level = a.level.compareTo(b.level);
        return level != 0 ? level > 0 : a.height() * a.kind.sizeFactor > b.height() * b.kind.sizeFactor;
    }

    /**
     * Whether a box in a view from above is the own car, drawn or real, in the middle of that picture. A detector can take
     * it for a vehicle.
     */
    public static boolean ownCar(Kind kind, float left, float top, float right, float bottom) {
        return (kind.group == Kind.Group.VEHICLE || kind == Kind.OBJECT) && left < 0.5f && right > 0.5f && top < 0.5f && bottom > 0.5f;
    }

    public synchronized void clear() {
        if (count > 0) changes++;
        count = 0;
    }

    /** The target belongs to the calling thread. */
    public synchronized void copyTo(Scene to) {
        to.count = count;
        to.placedMs = placedMs;
        System.arraycopy(seenMs, 0, to.seenMs, 0, count);
        System.arraycopy(kinds, 0, to.kinds, 0, count);
        System.arraycopy(ids, 0, to.ids, 0, count);
        System.arraycopy(levels, 0, to.levels, 0, count);
        System.arraycopy(boxes, 0, to.boxes, 0, count * 4);
    }
}
