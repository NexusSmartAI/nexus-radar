/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import com.hadesvault.radar.core.around.Traffic;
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
    /** What panel, widget and window show. */
    public static final int DISPLAY_CAR = 0, DISPLAY_PICTURES = 1;
    /** TRAFFIC_AUTO: as the app around Radar says; without it nobody knows. */
    public static final int TRAFFIC_AUTO = 0, TRAFFIC_LEFT = 1, TRAFFIC_RIGHT = 2;
    /**
     * Whether this is the car whose cameras were measured. The 360 app of the maker is the same in many cars, so nothing tells it
     * but the owner. METRES_ASK: he has not said anything, and then nothing is shown in metres.
     */
    public static final int METRES_ASK = 0, METRES_YES = 1, METRES_NO = 2;
    public static final int MAX_SOURCES = 8;

    public boolean noticeRead;
    /** That notice spoke of the video of the player's own recorder, so {@link AutoSetUp} does not ask for it again. */
    public boolean recorderNoticeRead;
    public boolean muted;
    /** 0 fewer alerts, 1 normal, 2 more alerts. */
    public int sensitivity = 1;
    public int theme = THEME_AUTO;
    public int display = DISPLAY_CAR;
    /** On which side of the road one drives here. */
    public int traffic = TRAFFIC_AUTO;
    public int metres = METRES_ASK;
    /** Start when the player starts, as far as Android allows it; with cameras it also asks for {@link #reverseChecked}. */
    public boolean startWithCar;
    /** The owner has tested that the reversing picture of the car comes while Radar runs. A new camera needs a new test. */
    public boolean reverseChecked;
    /** The views of the recorder were put in once, see {@link AutoSetUp}. */
    public boolean recorderSetUp;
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
        s.recorderNoticeRead = flag(m, "notice_recorder_read", false);
        s.muted = flag(m, "muted", s.muted);
        s.sensitivity = number(m, "sensitivity", s.sensitivity, 0, 2);
        s.theme = number(m, "theme", s.theme, THEME_AUTO, THEME_NIGHT);
        s.display = number(m, "display", s.display, DISPLAY_CAR, DISPLAY_PICTURES);
        s.traffic = number(m, "traffic", s.traffic, TRAFFIC_AUTO, TRAFFIC_RIGHT);
        s.metres = number(m, "metres", s.metres, METRES_ASK, METRES_NO);
        s.startWithCar = flag(m, "start_with_car", s.startWithCar);
        s.recorderSetUp = flag(m, "recorder_set_up", false);
        s.floating = flag(m, "floating", s.floating);
        for (FeatureId f : FeatureId.values()) s.setOn(f, flag(m, key(f), s.isOn(f)));
        for (int i = 0; i < MAX_SOURCES; i++) {
            SourceConfig c = SourceConfig.read(m, "s" + i + "_");
            if (c != null && s.source(c.id) == null) s.put(c);
        }
        s.reverseChecked = flag(m, "reverse_checked", false); // After put(), which takes it back.
        return s;
    }

    /** The warning about lanes was saved as switched on while it could not work yet; that was nobody's choice. */
    private static String key(FeatureId f) {
        return "feature_" + f.name() + (f == FeatureId.LANE_LEAVING ? "_2" : "");
    }

    /** Values are Boolean, Integer or String. */
    public Map<String, Object> toMap() {
        Map<String, Object> m = new HashMap<>();
        m.put("notice_read", noticeRead);
        m.put("notice_recorder_read", recorderNoticeRead);
        m.put("muted", muted);
        m.put("sensitivity", sensitivity);
        m.put("theme", theme);
        m.put("display", display);
        m.put("traffic", traffic);
        m.put("metres", metres);
        m.put("start_with_car", startWithCar);
        m.put("reverse_checked", reverseChecked);
        m.put("recorder_set_up", recorderSetUp);
        m.put("floating", floating);
        for (FeatureId f : FeatureId.values()) m.put(key(f), isOn(f));
        for (int i = 0; i < sources.size(); i++) sources.get(i).write(m, "s" + i + "_");
        return m;
    }

    /** @param recorder the notice spoke of the video of the player's own recorder */
    public void readNotice(boolean recorder) {
        noticeRead = true;
        recorderNoticeRead |= recorder;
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

    /** Radar opens cameras of the player, so nobody can know without a test whether the reversing picture still comes. */
    public boolean needsReverseTest() {
        for (SourceConfig c : sources) if (c.checked && c.isCamera()) return !reverseChecked;
        return false;
    }

    public boolean isOn(FeatureId f) {
        return on.contains(f);
    }

    public void setOn(FeatureId f, boolean value) {
        if (value) on.add(f);
        else on.remove(f);
    }

    /**
     * The colours of Radar's pages. Before Android 10 (29) there is no choice between day and night in Android, and its answer
     * would be white at night, so they are dark there until the owner chooses. A launcher that has not said its colours yet is dark.
     */
    public static int colours(int theme, boolean ownApp, int sdk) {
        return theme == THEME_AUTO && (!ownApp || sdk < 29) ? THEME_NIGHT : theme;
    }

    /** What the next tap chooses in the separate app. */
    public static int nextTheme(int theme, int sdk) {
        if (sdk >= 29) return (theme + 1) % 3;
        return colours(theme, true, sdk) == THEME_NIGHT ? THEME_DAY : THEME_NIGHT;
    }

    /** Detector answers below this score are ignored. */
    public float minScore() {
        return sensitivity == 0 ? 0.65f : sensitivity == 1 ? 0.5f : 0.4f;
    }

    /** @param told what the app around Radar says */
    public Traffic traffic(Traffic told) {
        return traffic == TRAFFIC_LEFT ? Traffic.LEFT_HAND : traffic == TRAFFIC_RIGHT ? Traffic.RIGHT_HAND : told;
    }

    /** All four views of the recorder that was measured are there. Only then it makes sense to ask whether the car is the measured one. */
    public boolean mayHaveMetres() {
        int n = 0;
        for (SourceConfig c : sources) if (c.checked && c.measured()) n++;
        return n == SourceConfig.RECORDER_PLACES.length;
    }

    /** An edition that is made for the measured car says it instead of its owner, but never against him. @return true when that is new */
    boolean inMeasuredCar() {
        if (metres != METRES_ASK) return false;
        metres = METRES_YES;
        return true;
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
