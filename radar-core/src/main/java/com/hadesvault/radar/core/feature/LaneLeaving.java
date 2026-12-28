/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.source.SourceConfig;

import java.util.HashMap;
import java.util.Map;

/**
 * Leaving the lane. It warns only after the car was in the middle of a well visible lane for a while, once for each time
 * it leaves. Radar does not know the indicator, so a wanted change of the lane warns too. Without lines it is silent.
 */
final class LaneLeaving implements Feature {
    private static final class Lane {
        final LaneFinder finder = new LaneFinder();
        long lastMs = Long.MIN_VALUE;
        float width;
        float place;
        long middleMs = -1;
        long edgeMs = -1;
        boolean ready;
        long warnedMs = Long.MIN_VALUE;
        int number;
    }

    private final Map<String, Lane> lanes = new HashMap<>();
    private volatile boolean seesLines;

    @Override
    public FeatureId id() {
        return FeatureId.LANE_LEAVING;
    }

    @Override
    public boolean linesReady(SourceConfig s) {
        return s.straight && s.horizon != SourceConfig.NO_LINE;
    }

    @Override
    public void look(Sight s, Hints out) {
        if (s.grey == null) return;
        Lane l = lanes.computeIfAbsent(s.source.id, k -> new Lane());
        l.finder.look(s.grey, s.source.horizon * Sight.GREY_H / 100);
        if (l.finder.found) seen(l, l.finder.left, l.finder.right, s.now);
        else if (l.lastMs == Long.MIN_VALUE || s.now - l.lastMs > Thresholds.LANE_LOST_MS) forget(l);
        tellLines(s.now);
        if (l.warnedMs != Long.MIN_VALUE && s.now - l.warnedMs <= Thresholds.LANE_SHOW_MS) {
            out.add(AlertLevel.WARNING, null, l.number);
        }
    }

    @Override
    public Reason waitsFor() {
        return seesLines ? Reason.NONE : Reason.WAITS_FOR_LINES;
    }

    private void tellLines(long now) {
        boolean any = false;
        for (Lane l : lanes.values()) any |= l.lastMs != Long.MIN_VALUE && now - l.lastMs <= Thresholds.LANE_LOST_MS;
        seesLines = any;
    }

    private static void forget(Lane l) {
        l.ready = false;
        l.middleMs = l.edgeMs = -1;
        l.lastMs = Long.MIN_VALUE;
    }

    private static void seen(Lane l, float left, float right, long now) {
        float width = right - left;
        float place = -left / width;
        if (l.lastMs == Long.MIN_VALUE || now - l.lastMs > Thresholds.LANE_LOST_MS) {
            forget(l);
            l.width = width;
            l.place = place;
        } else if (Math.abs(width / l.width - 1) > Thresholds.LANE_STEADY_WIDTH || Math.abs(place - l.place) > 0.25f) {
            // Other lines than before, for example of the next lane or of a crossing. Wait for the old ones.
            return;
        }
        float part = l.lastMs == Long.MIN_VALUE ? 1 : 1 - (float) Math.exp((l.lastMs - now) / 300f);
        l.lastMs = now;
        l.width += (width - l.width) * part;
        l.place += (place - l.place) * part;
        boolean middle = l.place >= Thresholds.LANE_MIDDLE && l.place <= 1 - Thresholds.LANE_MIDDLE;
        boolean edge = l.place <= Thresholds.LANE_EDGE || l.place >= 1 - Thresholds.LANE_EDGE;
        if (!middle) l.middleMs = -1;
        else if (l.middleMs < 0) l.middleMs = now;
        if (!edge) l.edgeMs = -1;
        else if (l.edgeMs < 0) l.edgeMs = now;
        if (middle && now - l.middleMs >= Thresholds.LANE_LEARN_MS) l.ready = true;
        if (l.ready && edge && now - l.edgeMs >= Thresholds.LANE_HOLD_MS) {
            l.ready = false;
            l.warnedMs = now;
            l.number++;
        }
    }

    @Override
    public void reset(String sourceId) {
        lanes.remove(sourceId);
        if (lanes.isEmpty()) seesLines = false;
    }
}
