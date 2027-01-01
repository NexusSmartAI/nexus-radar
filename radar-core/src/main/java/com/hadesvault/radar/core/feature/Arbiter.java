/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

import com.hadesvault.radar.core.detect.Kind;

import java.util.HashMap;
import java.util.Map;

/**
 * Makes one steady alert out of the hints of all features and sources and decides when a tone is due, without nagging.
 * Worker thread only.
 */
public final class Arbiter implements Hints {
    private static final FeatureId[] IDS = FeatureId.values();

    /** The strongest hint of one feature for one source. */
    private static final class Hint {
        AlertLevel level = AlertLevel.NONE;
        Kind kind;
        int objectId;
        boolean quiet;
        long untilMs;
    }

    /** What is shown, and what would be shown without the quiet hints: the tones come from that, so a quiet one never takes one away. */
    private static final class Shown {
        Alert alert = Alert.NONE;
        int objectId;
        boolean quiet;
        long levelMs;
    }

    public Alert alert = Alert.NONE;
    /** Level of the tone that is due now, or NONE. */
    public AlertLevel tone = AlertLevel.NONE;

    private final Map<String, Hint[]> hints = new HashMap<>();
    private Hint target;
    private FeatureId targetFeature;
    private String targetSource;

    private final Shown all = new Shown();
    private final Shown loud = new Shown();
    private boolean everToned;
    private long tonedMs;
    private Alert toned = Alert.NONE;
    private int tonedId;
    private int repeats;
    private long loudMs;
    private boolean calmed;
    /** When there was a quiet hint at last, and a red one, and whether it has had its tone. */
    private long quietMs, quietRedMs;
    private boolean quietToned;

    /** Starts one feature call: its old hints for this source go away. @param keepMs life of the new ones */
    public void begin(FeatureId feature, String sourceId, long now, long keepMs) {
        Hint[] all = hints.get(sourceId);
        if (all == null) {
            all = new Hint[IDS.length];
            for (int i = 0; i < all.length; i++) all[i] = new Hint();
            hints.put(sourceId, all);
        }
        target = all[feature.ordinal()];
        target.level = AlertLevel.NONE;
        target.untilMs = now + keepMs;
        targetFeature = feature;
        targetSource = sourceId;
    }

    @Override
    public void add(AlertLevel level, Kind kind, int id) {
        add(level, kind, id, false);
    }

    @Override
    public void quiet(AlertLevel level, Kind kind, int id) {
        add(level, kind, id, true);
    }

    private void add(AlertLevel level, Kind kind, int id, boolean quiet) {
        // With the same level stay with the same object.
        Shown before = quiet ? all : loud;
        boolean shown = id == before.objectId && targetFeature == before.alert.feature && targetSource.equals(before.alert.sourceId);
        if (level.compareTo(target.level) > 0 || level == target.level && level != AlertLevel.NONE && shown) {
            target.level = level;
            target.kind = kind;
            target.objectId = id;
            target.quiet = quiet;
        }
    }

    /** Takes back the hints of a feature that may not look now. */
    public void drop(FeatureId feature, String sourceId) {
        Hint[] all = hints.get(sourceId);
        if (all != null) all[feature.ordinal()].level = AlertLevel.NONE;
    }

    /** The source is gone or was changed. */
    public void drop(String sourceId) {
        hints.remove(sourceId);
    }

    public void update(long now) {
        choose(loud, false, now);
        choose(all, true, now);
        alert = all.alert;
        tone = dueTone(now);
        if (tone != AlertLevel.DANGER && dueQuiet(now)) tone = AlertLevel.DANGER;
    }

    private void choose(Shown s, boolean withQuiet, long now) {
        AlertLevel best = AlertLevel.NONE;
        Hint top = null;
        FeatureId feature = null;
        String source = null;
        for (Map.Entry<String, Hint[]> e : hints.entrySet()) {
            for (int i = 0; i < IDS.length; i++) {
                Hint h = e.getValue()[i];
                if (h.level == AlertLevel.NONE || now > h.untilMs || h.quiet && !withQuiet) continue;
                if (h.quiet) {
                    quietMs = now;
                    if (h.level == AlertLevel.DANGER) {
                        if (now - quietRedMs >= Thresholds.QUIET_AGAIN_MS) quietToned = false;
                        quietRedMs = now;
                    }
                }
                int more = h.level.compareTo(best);
                if (more > 0 || more == 0 && (h.quiet == top.quiet ? first(s.alert, IDS[i], e.getKey(), feature, source) : top.quiet)) {
                    best = h.level;
                    top = h;
                    feature = IDS[i];
                    source = e.getKey();
                }
            }
        }
        Alert alert = s.alert;
        if (best.compareTo(alert.level) >= 0 || now - s.levelMs > Thresholds.HOLD_MS) {
            s.levelMs = now;
            s.quiet = top != null && top.quiet;
            s.objectId = top == null ? 0 : top.objectId;
            Kind kind = top == null ? null : top.kind;
            if (best != alert.level || feature != alert.feature || kind != alert.kind
                    || source != null && !source.equals(alert.sourceId)) {
                s.alert = top == null ? Alert.NONE : new Alert(best, feature, source, kind);
            }
        }
    }

    /** Which one of two hints with the same level is shown. */
    private static boolean first(Alert alert, FeatureId f, String from, FeatureId top, String topFrom) {
        // A lasting notice about the camera itself must never hide something on the road.
        if (aboutCamera(f) != aboutCamera(top)) return aboutCamera(top);
        if (top == alert.feature && topFrom.equals(alert.sourceId)) return false;
        return f == alert.feature && from.equals(alert.sourceId) || f.ordinal() < top.ordinal();
    }

    private static boolean aboutCamera(FeatureId f) {
        return f == FeatureId.PICTURE_LOST || f == FeatureId.LENS;
    }

    private boolean dueQuiet(long now) {
        if (now - quietMs >= Thresholds.CALM_MS) quietToned = false;
        if (quietToned || !all.quiet || alert.level != AlertLevel.DANGER) return false;
        return quietToned = true;
    }

    private AlertLevel dueTone(long now) {
        Alert alert = loud.alert;
        AlertLevel level = alert.level;
        if (level.compareTo(AlertLevel.WARNING) < 0) {
            calmed |= now - loudMs >= Thresholds.CALM_MS;
            return AlertLevel.NONE;
        }
        loudMs = now;
        long since = now - tonedMs;
        long gap = level == AlertLevel.DANGER ? Thresholds.DANGER_GAP_MS : Thresholds.WARNING_GAP_MS;
        boolean higher = level.compareTo(toned.level) > 0 && since >= Thresholds.ESCALATION_GAP_MS;
        boolean other = calmed || loud.objectId != tonedId || alert.feature != toned.feature
                || !alert.sourceId.equals(toned.sourceId);
        boolean again = level == AlertLevel.DANGER && repeats < Thresholds.MAX_REPEATS;
        if (everToned && !higher && !(since >= gap && (other || again))) return AlertLevel.NONE;
        repeats = !everToned || higher || other ? 0 : repeats + 1;
        everToned = true;
        tonedMs = now;
        toned = alert;
        tonedId = loud.objectId;
        calmed = false;
        return level;
    }
}
