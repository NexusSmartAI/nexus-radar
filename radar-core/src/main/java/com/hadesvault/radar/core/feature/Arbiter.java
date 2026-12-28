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
        long untilMs;
    }

    public Alert alert = Alert.NONE;
    /** Level of the tone that is due now, or NONE. */
    public AlertLevel tone = AlertLevel.NONE;

    private final Map<String, Hint[]> hints = new HashMap<>();
    private Hint target;
    private FeatureId targetFeature;
    private String targetSource;

    private int objectId;
    private long levelMs;
    private boolean everToned;
    private long tonedMs;
    private Alert toned = Alert.NONE;
    private int tonedId;
    private int repeats;
    private long loudMs;
    private boolean calmed;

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
        // With the same level stay with the same object.
        boolean shown = id == objectId && targetFeature == alert.feature && targetSource.equals(alert.sourceId);
        if (level.compareTo(target.level) > 0 || level == target.level && level != AlertLevel.NONE && shown) {
            target.level = level;
            target.kind = kind;
            target.objectId = id;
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
        AlertLevel best = AlertLevel.NONE;
        Hint top = null;
        FeatureId feature = null;
        String source = null;
        for (Map.Entry<String, Hint[]> e : hints.entrySet()) {
            for (int i = 0; i < IDS.length; i++) {
                Hint h = e.getValue()[i];
                if (h.level == AlertLevel.NONE || now > h.untilMs) continue;
                int more = h.level.compareTo(best);
                if (more > 0 || more == 0 && first(IDS[i], e.getKey(), feature, source)) {
                    best = h.level;
                    top = h;
                    feature = IDS[i];
                    source = e.getKey();
                }
            }
        }
        if (best.compareTo(alert.level) >= 0 || now - levelMs > Thresholds.HOLD_MS) {
            levelMs = now;
            objectId = top == null ? 0 : top.objectId;
            Kind kind = top == null ? null : top.kind;
            if (best != alert.level || feature != alert.feature || kind != alert.kind
                    || source != null && !source.equals(alert.sourceId)) {
                alert = top == null ? Alert.NONE : new Alert(best, feature, source, kind);
            }
        }
        tone = dueTone(now);
    }

    /** Which one of two hints with the same level is shown. */
    private boolean first(FeatureId f, String from, FeatureId top, String topFrom) {
        // A lasting notice about the camera itself must never hide something on the road.
        if (aboutCamera(f) != aboutCamera(top)) return aboutCamera(top);
        if (top == alert.feature && topFrom.equals(alert.sourceId)) return false;
        return f == alert.feature && from.equals(alert.sourceId) || f.ordinal() < top.ordinal();
    }

    private static boolean aboutCamera(FeatureId f) {
        return f == FeatureId.PICTURE_LOST || f == FeatureId.LENS;
    }

    private AlertLevel dueTone(long now) {
        AlertLevel level = alert.level;
        if (level.compareTo(AlertLevel.WARNING) < 0) {
            calmed |= now - loudMs >= Thresholds.CALM_MS;
            return AlertLevel.NONE;
        }
        loudMs = now;
        long since = now - tonedMs;
        long gap = level == AlertLevel.DANGER ? Thresholds.DANGER_GAP_MS : Thresholds.WARNING_GAP_MS;
        boolean higher = level.compareTo(toned.level) > 0 && since >= Thresholds.ESCALATION_GAP_MS;
        boolean other = calmed || objectId != tonedId || alert.feature != toned.feature
                || !alert.sourceId.equals(toned.sourceId);
        boolean again = level == AlertLevel.DANGER && repeats < Thresholds.MAX_REPEATS;
        if (everToned && !higher && !(since >= gap && (other || again))) return AlertLevel.NONE;
        repeats = !everToned || higher || other ? 0 : repeats + 1;
        everToned = true;
        tonedMs = now;
        toned = alert;
        tonedId = objectId;
        calmed = false;
        return level;
    }
}
