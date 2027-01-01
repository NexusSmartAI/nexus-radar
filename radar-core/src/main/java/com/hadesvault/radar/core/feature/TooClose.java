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

    /** One of the two limits: how long the gap has been below it. One look beyond it can be a place that jumped, so it ends nothing. */
    private static final class Limit {
        private long lastedMs = NOT;
        private boolean beyond;
        private boolean on;

        /** @param counts false: this look lets the time neither run nor begin @param passedMs since the look before */
        void look(boolean below, boolean counts, long passedMs) {
            if (!below) {
                if (beyond || lastedMs == NOT || passedMs > Thresholds.GAP_HOLD_MS) {
                    clear();
                    return;
                }
                beyond = true;
                lastedMs += passedMs;
                return;
            }
            beyond = false;
            if (counts) lastedMs = lastedMs == NOT ? 0 : lastedMs + passedMs;
        }

        /** Only with a vehicle that is surely there. */
        void begin() {
            on |= !beyond && lastedMs >= Thresholds.GAP_HOLD_MS;
        }

        void clear() {
            lastedMs = NOT;
            beyond = on = false;
        }
    }

    /** What is known about the way ahead of one source. The tracker can give the same vehicle a new number, so its place counts too. */
    private static final class Following {
        private final Limit careful = new Limit(), danger = new Limit();
        private long seenMs = NOT;
        /** The vehicle that counted at last, and its place in metres. */
        private int id;
        private float gap, aside;

        boolean running() {
            return careful.lastedMs != NOT;
        }

        boolean same(Track t, float aside) {
            return t.id == id || Math.abs(t.gap - gap) <= Thresholds.GAP_SAME_M && Math.abs(aside - this.aside) <= Thresholds.GAP_SAME_ASIDE_M;
        }

        AlertLevel level() {
            return danger.on ? AlertLevel.DANGER : careful.on ? AlertLevel.WARNING : AlertLevel.NONE;
        }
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
    public boolean needsPlaces(SourceConfig s) {
        return s.measured();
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
        Track ahead = nearest(s, f);
        if (ahead == null) {
            // One look can miss it. That neither starts nor ends anything.
            if (f.seenMs == NOT || s.now - f.seenMs > s.keepMs) sources.remove(s.source.id);
            else if (f.level() != AlertLevel.NONE) out.quiet(f.level(), null, 1);
            return;
        }
        float aside = aside(ahead);
        boolean same = f.running() && f.same(ahead, aside);
        if (!same && ahead.gap < f.gap) {
            // Somebody else has come in between: the time behind the other one is not his.
            if (!f.careful.on) f.careful.clear();
            if (!f.danger.on) f.danger.clear();
        }
        long passed = f.seenMs == NOT ? 0 : s.now - f.seenMs;
        f.seenMs = s.now;
        f.id = ahead.id;
        f.gap = ahead.gap;
        f.aside = aside;
        float seconds = ahead.gap / (s.motion.kmh / 3.6f);
        // Who drives away makes the room himself: meanwhile no time runs.
        boolean counts = !(ahead.grows && ahead.growth <= -Thresholds.SOME_GROWTH);
        boolean low = below(f.careful, ahead.gap, seconds, Thresholds.GAP_CAREFUL_S, Thresholds.GAP_CAREFUL_END_S);
        f.careful.look(low, counts, passed);
        f.danger.look(below(f.danger, ahead.gap, seconds, Thresholds.GAP_DANGER_S, Thresholds.GAP_DANGER_END_S), counts, passed);
        if (ahead.confirmed && counts) {
            f.careful.begin();
            f.danger.begin();
        }
        AlertLevel level = f.level();
        if (level == AlertLevel.NONE) return;
        if (ahead.confirmed && (low || same)) ahead.raise(id(), level);
        out.quiet(level, null, 1);
    }

    private static boolean below(Limit l, float gap, float seconds, float begin, float end) {
        return gap <= (l.on ? Thresholds.GAP_FAR_END_M : Thresholds.GAP_FAR_M) && seconds < (l.on ? end : begin);
    }

    /**
     * The nearest vehicle that this look has really seen in the way ahead, or null. One that is not confirmed yet only when it stands
     * where the last one was: then it is the same one with a new number.
     */
    private Track nearest(Sight s, Following f) {
        Tracker objects = s.objects;
        Zone zone = s.source.zone();
        Track best = null;
        for (int i = 0; i < objects.count; i++) {
            Track t = objects.tracks[i];
            if (!t.matched || !t.kind.rolls()) continue;
            // Each one that is there, so that its speed is known as soon as it comes into the way.
            TrackMemory.Entry m = memory.of(s.source.id, t, s.keepMs);
            if (Float.isNaN(t.gap) || !t.inWay || !Boxes.onTheWay(t, zone) || crosses(m)) continue;
            float aside = aside(t);
            boolean same = f.running() && f.same(t, aside);
            if (!t.confirmed && !same || Math.abs(aside) > (same ? Thresholds.GAP_ASIDE_END_M : Thresholds.GAP_ASIDE_M)) continue;
            if (best == null || t.gap < best.gap) best = t;
        }
        return best;
    }

    /** Metres from the middle of the own way to the middle of its near end, to the right. */
    private static float aside(Track t) {
        double turn = ((t.left + t.right) / 2 - 0.5) * WIDE;
        return (float) ((t.gap + CAMERA) * Math.tan(Math.max(-1.5, Math.min(1.5, turn))));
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
