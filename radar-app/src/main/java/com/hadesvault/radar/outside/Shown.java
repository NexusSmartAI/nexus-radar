package com.hadesvault.radar.outside;

import android.content.Context;

import com.hadesvault.radar.Names;
import com.hadesvault.radar.R;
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
        /** Null while the picture is live. */
        final String problem;
        /** Null when the boxes are not up to date. */
        final Scene scene;
        final AlertLevel level;
        /** Why a live picture has no boxes, so that it does not look like "nothing there". Null when objects are looked for. */
        final String note;

        Tile(String id, String place, String problem, Scene scene, AlertLevel level, String note) {
            this.id = id;
            this.place = place;
            this.problem = problem;
            this.scene = scene;
            this.level = level;
            this.note = note;
        }
    }

    /** Not a value of the interface: no live picture, so there is nothing to say about the detection. */
    static final int DETECTION_UNKNOWN = -1;

    final boolean running;
    /** Another app has taken a camera, for example the factory reversing view. */
    final boolean takenAway;
    final List<Tile> tiles;
    final AlertLevel level;
    /** Empty without an alert. */
    final String alert;
    /** What to say when there is no picture at all. */
    final String message;
    /** RadarContract.DETECTION_... for the live pictures, or DETECTION_UNKNOWN. */
    final int detection;

    private Shown(boolean running, boolean takenAway, List<Tile> tiles, AlertLevel level, String alert, String message,
            int detection) {
        this.running = running;
        this.takenAway = takenAway;
        this.tiles = tiles;
        this.level = level;
        this.alert = alert;
        this.message = message;
        this.detection = detection;
    }

    static Shown of(Context c, RadarState s, int max) {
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
            for (int i : ViewChoice.pick(views, s.alert.sourceId, reversing, max)) {
                SourceView v = s.sources.get(i);
                // The states of the detection say nothing about a missing picture.
                int problem = v.banner.compareTo(Banner.NOT_AVAILABLE) < 0 ? Names.of(v) : R.string.outside_no_picture;
                tiles.add(new Tile(v.config.id, c.getString(Names.of(v.config.place)),
                        v.live() ? null : c.getString(problem), v.live() && v.banner.live() ? v.scene : null,
                        v.live() && v.config.id.equals(s.alert.sourceId) ? s.alert.level : AlertLevel.NONE,
                        v.live() && !v.banner.live() ? c.getString(Names.of(v)) : null));
                if (v.live()) live.add(v.banner);
            }
        }
        int message = !s.running ? R.string.outside_stopped : s.settingUp ? R.string.outside_setting_up
                : R.string.outside_no_picture;
        return new Shown(s.running, taken, tiles, s.running ? s.alert.level : AlertLevel.NONE,
                s.running ? Names.of(c, s.alert, s) : "", c.getString(message), detection(live));
    }

    /** The worst of all live pictures. */
    static int detection(List<Banner> live) {
        if (live.isEmpty()) return DETECTION_UNKNOWN;
        if (live.contains(Banner.STOPPED)) return RadarContract.DETECTION_STOPPED;
        if (live.contains(Banner.NOT_AVAILABLE)) return RadarContract.DETECTION_NOT_AVAILABLE;
        return live.contains(Banner.STARTING) ? RadarContract.DETECTION_STARTING : RadarContract.DETECTION_RUNNING;
    }

    /** Empty when objects are looked for, or when there is no live picture. */
    String note() {
        for (Tile t : tiles) {
            if (t.note != null) return t.note;
        }
        return "";
    }

    List<String> ids() {
        List<String> out = new ArrayList<>(tiles.size());
        for (Tile t : tiles) out.add(t.id);
        return out;
    }

    boolean live() {
        for (Tile t : tiles) {
            if (t.problem == null) return true;
        }
        return false;
    }

    int panelState() {
        return !running ? RadarContract.STATE_STOPPED : live() ? RadarContract.STATE_LIVE : RadarContract.STATE_NO_PICTURE;
    }

    int panelLevel() {
        switch (level) {
            case NOTICE: return RadarContract.LEVEL_NOTICE;
            case WARNING: return RadarContract.LEVEL_WARNING;
            case DANGER: return RadarContract.LEVEL_DANGER;
            default: return RadarContract.LEVEL_NONE;
        }
    }
}
