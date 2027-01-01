/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.Zone;
import com.hadesvault.radar.core.detect.Track;
import com.hadesvault.radar.core.detect.Tracker;
import com.hadesvault.radar.core.source.SourceConfig;

import java.util.HashMap;
import java.util.Map;

/**
 * Too close behind the vehicle ahead, as a rough time gap. With the measured cameras it comes from the place in metres, see
 * {@link Track#gap}: low is a silent warning, very low a danger with one tone. With another straight camera the two drawn lines and
 * the lower edge of the vehicle give it on a flat road: low is a silent notice, very low a warning. Only the class leaves this
 * file, never metres.
 */
final class TooClose implements Feature {
    /** What {@link SourceConfig#markRow} means. */
    private static final float MARK_METRES = 5;
    /** Radians from the left to the right edge of the measured front picture, and metres from its camera to the front of the car. */
    private static final float WIDE = 3.5f, CAMERA = 0.25f;
    private static final long NOT = Long.MIN_VALUE;

    /** What is known about the way ahead of one source, whichever vehicle is there: the tracker can give the same one a new number. */
    private static final class Following {
        private long lowMs = NOT, veryLowMs = NOT, seenMs = NOT;
        private AlertLevel level = AlertLevel.NONE;
        /** The vehicle that counted at last. */
        private int id;
    }

    private final TrackMemory memory = new TrackMemory();
    private final Map<String, Following> sources = new HashMap<>();

    @Override
    public FeatureId id() {
        return FeatureId.TOO_CLOSE;
    }

    /** In a fisheye picture rows do not stand for distances in this way, but the measured one has places in metres. */
    @Override
    public boolean linesReady(SourceConfig s) {
        return s.measured() || s.straight && s.horizon != SourceConfig.NO_LINE && s.markRow != SourceConfig.NO_LINE;
    }

    /** The drawn lines are too rough for short ways. */
    @Override
    public boolean worksAt(SourceConfig s, float kmh) {
        return s.measured() || kmh >= Thresholds.GAP_LINES_MIN;
    }

    @Override
    public void look(Sight s, Hints out) {
        if (s.objects == null || !s.motion.known()) return;
        if (!worksAt(s.source, s.motion.kmh)) {
            reset(s.source.id);
            return;
        }
        if (s.source.measured()) {
            inMetres(s, out);
            return;
        }
        Track ahead = Boxes.ahead(s.objects, s.source.zone());
        if (ahead == null) return;
        TrackMemory.Entry m = memory.of(s.source.id, ahead, s.keepMs);
        AlertLevel level = level(gap(ahead.bottom, s.source, s.motion.kmh));
        if (!m.lasts(level != AlertLevel.NONE, s.now, Thresholds.GAP_HOLD_MS)) return;
        ahead.raise(id(), level);
        out.add(level, null, ahead.id);
    }

    private void inMetres(Sight s, Hints out) {
        Following f = sources.computeIfAbsent(s.source.id, k -> new Following());
        boolean was = f.level != AlertLevel.NONE;
        Track ahead = nearest(s, was ? f.id : 0);
        if (ahead == null) {
            // One look can miss it. That neither starts nor ends anything.
            if (f.seenMs == NOT || s.now - f.seenMs > s.keepMs) sources.remove(s.source.id);
            else if (was) out.quiet(f.level, null, 1);
            return;
        }
        f.seenMs = s.now;
        f.id = ahead.id;
        float seconds = ahead.gap / (s.motion.kmh / 3.6f);
        boolean far = ahead.gap > (was ? Thresholds.GAP_FAR_END_M : Thresholds.GAP_FAR_M);
        // Who drives away makes the room himself: that starts nothing.
        boolean leaves = ahead.grows && ahead.growth <= -Thresholds.SOME_GROWTH;
        boolean low = !far && (was || !leaves) && seconds < (was ? Thresholds.GAP_CAREFUL_END_S : Thresholds.GAP_CAREFUL_S);
        was = f.level == AlertLevel.DANGER;
        boolean veryLow = !far && (was || !leaves) && seconds < (was ? Thresholds.GAP_DANGER_END_S : Thresholds.GAP_DANGER_S);
        f.lowMs = !low ? NOT : f.lowMs == NOT ? s.now : f.lowMs;
        f.veryLowMs = !veryLow ? NOT : f.veryLowMs == NOT ? s.now : f.veryLowMs;
        f.level = lasts(f.veryLowMs, s.now) ? AlertLevel.DANGER : lasts(f.lowMs, s.now) ? AlertLevel.WARNING : AlertLevel.NONE;
        if (f.level == AlertLevel.NONE) return;
        ahead.raise(id(), f.level);
        out.quiet(f.level, null, 1);
    }

    private static boolean lasts(long since, long now) {
        return since != NOT && now - since >= Thresholds.GAP_HOLD_MS;
    }

    /** The nearest vehicle that this look has really seen in the way ahead, or null. @param same number of the one that there is an alert about, or 0 */
    private Track nearest(Sight s, int same) {
        Tracker objects = s.objects;
        Zone zone = s.source.zone();
        Track best = null;
        for (int i = 0; i < objects.count; i++) {
            Track t = objects.tracks[i];
            if (!t.confirmed || !t.matched || !t.kind.rolls()) continue;
            // Each one that is there, so that its speed is known as soon as it comes into the way.
            TrackMemory.Entry m = memory.of(s.source.id, t, s.keepMs);
            float aside = t.id == same ? Thresholds.GAP_ASIDE_END_M : Thresholds.GAP_ASIDE_M;
            if (Float.isNaN(t.gap) || !t.inWay || !Boxes.onTheWay(t, zone) || aside(t) > aside || crosses(m)) continue;
            if (best == null || t.gap < best.gap) best = t;
        }
        return best;
    }

    /** Metres from the middle of the own way to the middle of its near end. */
    private static float aside(Track t) {
        double turn = ((t.left + t.right) / 2 - 0.5) * WIDE;
        return (float) Math.abs((t.gap + CAMERA) * Math.tan(Math.max(-1.5, Math.min(1.5, turn))));
    }

    private static boolean crosses(TrackMemory.Entry m) {
        return Math.abs(m.speed()) >= Thresholds.CROSS_MIN_SPEED;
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
        sources.remove(sourceId);
    }
}
