/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import android.content.Context;

import com.hadesvault.radar.Names;
import com.hadesvault.radar.Symbols;
import com.hadesvault.radar.Watch;
import com.hadesvault.radar.Watched;
import com.hadesvault.radar.host.R;
import com.hadesvault.radar.car.CarReading;
import com.hadesvault.radar.car.CarState;
import com.hadesvault.radar.client.RadarContract;
import com.hadesvault.radar.core.Banner;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.SourceView;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.feature.Motion;

import java.util.ArrayList;
import java.util.List;

/** What widget, panel and window show at one moment. Does not change, except for the scenes, which are safe to copy. */
final class Shown {
    static final class Tile {
        final String id;
        final String place;
        /** The place, and what is wrong when it is not fully watched: "Rear" or "Rear: not watched". */
        final String label;
        final boolean live;
        /** Null when the boxes are not up to date. */
        final Scene scene;
        final AlertLevel level;

        Tile(String id, String place, String label, boolean live, Scene scene, AlertLevel level) {
            this.id = id;
            this.place = place;
            this.label = label;
            this.live = live;
            this.scene = scene;
            this.level = level;
        }
    }

    /** Not a value of the interface: no live picture, so there is nothing to say about the detection. */
    static final int DETECTION_UNKNOWN = -1;

    final boolean running;
    /** No camera and no part of the screen has been confirmed. */
    final boolean nothingSetUp;
    /** Another app has taken a camera, for example the factory reversing view. */
    final boolean takenAway;
    final List<Tile> tiles;
    final AlertLevel level;
    /** Empty without an alert. */
    final String alert;
    /** Without the first word; the colour says the same. */
    final String alertBrief;
    /** The symbol for the alert, see {@link Symbols}; NONE without one. */
    final int symbol;
    /** The one line about the state: which sides are watched, or why nothing is. */
    final String title;
    /** What helps when there is no picture at all; can be empty. */
    final String hint;
    /** RadarContract.DETECTION_... for the live pictures, or DETECTION_UNKNOWN. */
    final int detection;
    /** What the car from above shows; null when the camera pictures are shown. */
    final CarState car;
    private final List<String> ids = new ArrayList<>();

    private Shown(boolean running, boolean nothingSetUp, boolean takenAway, List<Tile> tiles, AlertLevel level, String alert,
            String alertBrief, int symbol, String title, String hint, int detection, CarState car) {
        this.running = running;
        this.nothingSetUp = nothingSetUp;
        this.takenAway = takenAway;
        this.tiles = tiles;
        this.level = level;
        this.alert = alert;
        this.alertBrief = alertBrief;
        this.symbol = symbol;
        this.hint = hint;
        this.detection = detection;
        this.title = title;
        this.car = car;
        if (car != null) return;
        for (Tile t : tiles) ids.add(t.id);
    }

    /**
     * @param max so many pictures have room
     * @param car the car from above instead of pictures; it always shows all views of the surroundings
     */
    static Shown of(Context c, RadarState s, int max, boolean car) {
        List<Tile> tiles = new ArrayList<>();
        List<Banner> live = new ArrayList<>();
        boolean taken = s.otherApp;
        for (SourceView v : s.sources) taken |= v.banner == Banner.CAMERA_IN_USE || v.banner == Banner.CAMERA_LOST;
        if (s.running && !s.settingUp) {
            List<ViewChoice.View> views = new ArrayList<>();
            for (SourceView v : s.sources) {
                views.add(new ViewChoice.View(v.config.id, v.config.place, v.live()));
            }
            boolean reversing = s.motion.choice == Motion.Choice.REVERSING;
            for (int i : ViewChoice.pick(views, s.alert.sourceId, reversing, car ? views.size() : max)) {
                SourceView v = s.sources.get(i);
                String place = Names.begin(c.getString(Names.of(v.config.place)));
                Watch watch = Watch.of(v.live(), v.banner);
                tiles.add(new Tile(v.config.id, place, watch == Watch.YES ? place : Names.side(c, v.config.place, watch), v.live(),
                        v.live() && v.banner.live() ? v.scene : null,
                        v.live() && v.config.id.equals(s.alert.sourceId) ? s.alert.level : AlertLevel.NONE));
                if (v.live()) live.add(v.banner);
            }
        }
        boolean on = s.running && !s.settingUp && !s.nothingSetUp;
        String title = !on ? c.getString(s.settingUp ? R.string.outside_setting_up
                : s.nothingSetUp ? R.string.outside_no_camera : R.string.outside_stopped) : Names.title(c, Watched.of(s));
        String hint = s.settingUp ? "" : s.nothingSetUp ? c.getString(R.string.outside_no_camera_hint)
                : !s.running ? c.getString(R.string.outside_stopped_hint)
                : on && live.isEmpty() ? Names.help(c, s) : "";
        AlertLevel level = s.running ? s.alert.level : AlertLevel.NONE;
        String alert = s.running ? Names.of(c, s.alert, s) : "";
        String alertBrief = s.running ? Names.brief(c, s.alert, s) : "";
        int symbol = s.running ? Symbols.of(s.alert) : Symbols.NONE;
        CarState from = !car ? null : CarReading.of(s, new CarState.Say(level, alert, alertBrief, title, hint,
                Names.word(c, level), s.running ? Names.what(c, s.alert) : "", s.running ? Names.side(c, s.alert, s) : ""));
        return new Shown(s.running, s.nothingSetUp, taken, tiles, level, alert, alertBrief, symbol, title, hint, detection(live), from);
    }

    /** What must be seen without waiting. @param before what was shown last, null for nothing */
    boolean alertDiffers(Shown before) {
        return before == null || before.level != level || !before.alert.equals(alert);
    }

    /** The thing of the alert has its mark in this picture, so its symbol beside the words would be one too many. */
    static boolean marked(Scene drawn, int symbol, AlertLevel level) {
        for (int i = 0; i < drawn.count; i++) {
            if (level != AlertLevel.NONE && drawn.levels[i] == level && drawn.kinds[i].ordinal() == symbol) return true;
        }
        return false;
    }

    /** The worst of all live pictures. */
    static int detection(List<Banner> live) {
        if (live.isEmpty()) return DETECTION_UNKNOWN;
        // Too slow, or left out because of that, counts as stopped: another app must not say that the detection is running.
        if (live.contains(Banner.STOPPED) || live.contains(Banner.DETECTION_OFF) || live.contains(Banner.TOO_SLOW)
                || live.contains(Banner.SELDOM)) {
            return RadarContract.DETECTION_STOPPED;
        }
        if (live.contains(Banner.NOT_AVAILABLE)) return RadarContract.DETECTION_NOT_AVAILABLE;
        return live.contains(Banner.STARTING) ? RadarContract.DETECTION_STARTING : RadarContract.DETECTION_RUNNING;
    }

    /** The views whose pictures are drawn; empty for the car from above. */
    List<String> ids() {
        return ids;
    }

    boolean live() {
        for (Tile t : tiles) {
            if (t.live) return true;
        }
        return false;
    }

    int panelState() {
        return !running ? RadarContract.STATE_STOPPED : live() ? RadarContract.STATE_LIVE : RadarContract.STATE_NO_PICTURE;
    }

    int panelLevel() {
        return panelLevel(level);
    }

    static int panelLevel(AlertLevel level) {
        switch (level) {
            case NOTICE: return RadarContract.LEVEL_NOTICE;
            case WARNING: return RadarContract.LEVEL_WARNING;
            case DANGER: return RadarContract.LEVEL_DANGER;
            default: return RadarContract.LEVEL_NONE;
        }
    }
}
