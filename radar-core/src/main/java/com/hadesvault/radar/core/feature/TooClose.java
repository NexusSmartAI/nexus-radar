/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.detect.Track;
import com.hadesvault.radar.core.source.SourceConfig;

/**
 * Too close behind the vehicle ahead. The two drawn lines and the lower edge of the vehicle give a rough time gap on a
 * flat road. Only its class leaves this file: low is a silent notice, very low a warning. Never metres.
 */
final class TooClose implements Feature {
    /** What {@link SourceConfig#markRow} means. */
    private static final float MARK_METRES = 5;
    private final TrackMemory memory = new TrackMemory();

    @Override
    public FeatureId id() {
        return FeatureId.TOO_CLOSE;
    }

    /** In a fisheye picture rows do not stand for distances in this way. */
    @Override
    public boolean linesReady(SourceConfig s) {
        return s.straight && s.horizon != SourceConfig.NO_LINE && s.markRow != SourceConfig.NO_LINE;
    }

    @Override
    public void look(Sight s, Hints out) {
        if (s.objects == null || !s.motion.known()) return;
        Track ahead = Boxes.ahead(s.objects, s.source.zone());
        if (ahead == null) return;
        TrackMemory.Entry m = memory.of(s.source.id, ahead, s.keepMs);
        AlertLevel level = level(gap(ahead.bottom, s.source, s.motion.kmh));
        if (!m.lasts(level != AlertLevel.NONE, s.now, Thresholds.GAP_HOLD_MS)) return;
        ahead.raise(id(), level);
        out.add(level, null, ahead.id);
    }

    /** Seconds, or NaN when this row says nothing. */
    static float gap(float bottom, SourceConfig c, float kmh) {
        float horizon = c.horizon / 100f;
        float below = bottom - horizon;
        if (below < Thresholds.GAP_MIN_BELOW_HORIZON || kmh <= 0) return Float.NaN;
        return MARK_METRES * (c.markRow / 100f - horizon) / below / (kmh / 3.6f);
    }

    static AlertLevel level(float gap) {
        return gap < Thresholds.GAP_VERY_LOW_S ? AlertLevel.WARNING
                : gap < Thresholds.GAP_LOW_S ? AlertLevel.NOTICE : AlertLevel.NONE;
    }

    @Override
    public void reset(String sourceId) {
        memory.reset(sourceId);
    }
}
