/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import com.hadesvault.radar.core.feature.FeatureId;
import com.hadesvault.radar.core.source.SourceConfig;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * All settings that the parts share. Values from the file are checked, because an old or damaged file must not stop the
 * app. Main thread only; after a change call {@link Radar#save()}.
 */
public final class RadarSettings {
    public static final int THEME_AUTO = 0, THEME_DAY = 1, THEME_NIGHT = 2;
    public static final int MAX_SOURCES = 8;

    public boolean noticeRead;
    public boolean muted;
    /** 0 fewer alerts, 1 normal, 2 more alerts. */
    public int sensitivity = 1;
    public int theme = THEME_AUTO;
    /** Start when the player starts, as far as Android allows it; also asks for {@link #reverseChecked}. */
    public boolean startWithCar;
    /** The owner has tested that the reversing picture of the car comes while Radar runs. A new camera needs a new test. */
    public boolean reverseChecked;
    /** Small window over other apps while Radar runs. */
    public boolean floating;
    /** In the order of the screen; at most MAX_SOURCES, each ID once. */
    private final List<SourceConfig> sources = new ArrayList<>();
    private final Set<FeatureId> on = EnumSet.noneOf(FeatureId.class);

    public RadarSettings() {
        for (FeatureId f : FeatureId.values()) {
            if (!f.experimental) on.add(f);
        }
    }

    public static RadarSettings from(Map<String, ?> m) {
        RadarSettings s = new RadarSettings();
        s.noticeRead = flag(m, "notice_read", s.noticeRead);
        s.muted = flag(m, "muted", s.muted);
        s.sensitivity = number(m, "sensitivity", s.sensitivity, 0, 2);
        s.theme = number(m, "theme", s.theme, THEME_AUTO, THEME_NIGHT);
        s.startWithCar = flag(m, "start_with_car", s.startWithCar);
        s.floating = flag(m, "floating", s.floating);
        for (FeatureId f : FeatureId.values()) s.setOn(f, flag(m, "feature_" + f.name(), s.isOn(f)));
        for (int i = 0; i < MAX_SOURCES; i++) {
            SourceConfig c = SourceConfig.read(m, "s" + i + "_");
            if (c != null && s.source(c.id) == null) s.put(c);
        }
        s.reverseChecked = flag(m, "reverse_checked", false); // After put(), which takes it back.
        return s;
    }

    /** Values are Boolean, Integer or String. */
    public Map<String, Object> toMap() {
        Map<String, Object> m = new HashMap<>();
        m.put("notice_read", noticeRead);
        m.put("muted", muted);
        m.put("sensitivity", sensitivity);
        m.put("theme", theme);
        m.put("start_with_car", startWithCar);
        m.put("reverse_checked", reverseChecked);
        m.put("floating", floating);
        for (FeatureId f : FeatureId.values()) m.put("feature_" + f.name(), isOn(f));
        for (int i = 0; i < sources.size(); i++) sources.get(i).write(m, "s" + i + "_");
        return m;
    }

    /** Copies; put a changed one back with {@link #put}. */
    public List<SourceConfig> sources() {
        List<SourceConfig> out = new ArrayList<>(sources.size());
        for (SourceConfig c : sources) out.add(c.copy());
        return out;
    }

    /** Copies of those that the user has confirmed. Only these may be opened and shown; the others are unfinished. */
    public List<SourceConfig> confirmed() {
        List<SourceConfig> out = sources();
        out.removeIf(c -> !c.checked);
        return out;
    }

    /** @return a copy, or null */
    public SourceConfig source(String id) {
        for (SourceConfig c : sources) {
            if (c.id.equals(id)) return c.copy();
        }
        return null;
    }

    /** Adds the source or replaces the one with the same ID. @return false when there are too many */
    public boolean put(SourceConfig changed) {
        SourceConfig c = changed.copy();
        c.clean();
        for (int i = 0; i < sources.size(); i++) {
            if (!sources.get(i).id.equals(c.id)) continue;
            sources.set(i, c);
            return true;
        }
        if (sources.size() >= MAX_SOURCES) return false;
        if (c.isCamera()) reverseChecked = false;
        return sources.add(c);
    }

    public void removeSource(String id) {
        sources.removeIf(c -> c.id.equals(id));
    }

    public boolean isOn(FeatureId f) {
        return on.contains(f);
    }

    public void setOn(FeatureId f, boolean value) {
        if (value) on.add(f);
        else on.remove(f);
    }

    /** Detector answers below this score are ignored. */
    public float minScore() {
        return sensitivity == 0 ? 0.65f : sensitivity == 1 ? 0.5f : 0.4f;
    }

    private static boolean flag(Map<String, ?> m, String key, boolean def) {
        Object v = m.get(key);
        return v instanceof Boolean ? (Boolean) v : def;
    }

    private static int number(Map<String, ?> m, String key, int def, int min, int max) {
        Object v = m.get(key);
        return v instanceof Integer ? Math.max(min, Math.min(max, (Integer) v)) : def;
    }
}
