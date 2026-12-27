package com.hadesvault.radar.core;

import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.Track;
import com.hadesvault.radar.core.detect.Tracker;
import com.hadesvault.radar.core.feature.AlertLevel;

/** The objects on the last picture of one source. The worker writes it; other threads read it with {@link #copyTo}. */
public final class Scene {
    public int count;
    public final Kind[] kinds = new Kind[Tracker.MAX];
    public final AlertLevel[] levels = new AlertLevel[Tracker.MAX];
    /** Left, top, right, bottom for each object, as shares of the picture. */
    public final float[] boxes = new float[Tracker.MAX * 4];

    synchronized void fill(Tracker tracker) {
        count = 0;
        for (int i = 0; i < tracker.count; i++) {
            Track t = tracker.tracks[i];
            if (!t.confirmed) continue;
            kinds[count] = t.kind;
            levels[count] = t.level;
            boxes[count * 4] = t.left;
            boxes[count * 4 + 1] = t.top;
            boxes[count * 4 + 2] = t.right;
            boxes[count * 4 + 3] = t.bottom;
            count++;
        }
    }

    public synchronized void clear() {
        count = 0;
    }

    /** The target belongs to the calling thread. */
    public synchronized void copyTo(Scene to) {
        to.count = count;
        System.arraycopy(kinds, 0, to.kinds, 0, count);
        System.arraycopy(levels, 0, to.levels, 0, count);
        System.arraycopy(boxes, 0, to.boxes, 0, count * 4);
    }
}
