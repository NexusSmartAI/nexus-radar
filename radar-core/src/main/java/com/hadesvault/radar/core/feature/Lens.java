/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.feature.LensCheck.Finding;

import java.util.HashMap;
import java.util.Map;

/**
 * Lens dirty, covered, dazzled or too dark, for some time. A silent notice: at night an unlit side is simply dark, but
 * the driver should know that Radar sees nothing there.
 */
final class Lens implements Feature {
    private static final class Seen {
        Finding candidate = Finding.NOTHING_FOUND;
        long sinceMs;
        Finding shown = Finding.NOTHING_FOUND;
    }

    private final LensCheck check = new LensCheck();
    private final Map<String, Seen> sources = new HashMap<>();

    @Override
    public FeatureId id() {
        return FeatureId.LENS;
    }

    @Override
    public void look(Sight s, Hints out) {
        if (s.grey == null) return;
        Seen seen = sources.computeIfAbsent(s.source.id, k -> new Seen());
        Finding f = check.look(s.grey, s.source.horizon > 0 ? s.source.horizon / 100f : s.source.zone().top);
        if (f != seen.candidate) {
            seen.candidate = f;
            seen.sinceMs = s.now;
        }
        long wait = f == Finding.NOTHING_FOUND ? Thresholds.LENS_END_MS
                : f == Finding.BLURRED ? Thresholds.LENS_BLUR_HOLD_MS : Thresholds.LENS_HOLD_MS;
        if (s.now - seen.sinceMs >= wait) seen.shown = f;
        if (seen.shown != Finding.NOTHING_FOUND) out.add(AlertLevel.NOTICE, null, 1);
    }

    @Override
    public void reset(String sourceId) {
        sources.remove(sourceId);
    }
}
