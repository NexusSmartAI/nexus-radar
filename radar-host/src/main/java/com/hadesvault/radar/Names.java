/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar;

import com.hadesvault.radar.host.R;

import android.content.Context;

import com.hadesvault.radar.core.Banner;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.SourceView;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.Alert;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.feature.FeatureId;
import com.hadesvault.radar.core.feature.FeatureStatus;
import com.hadesvault.radar.core.feature.Reason;
import com.hadesvault.radar.core.source.Place;

/** Texts for the values of the engine, the same on all surfaces. */
public final class Names {
    private Names() {
    }

    /** "Careful: Person, rear"; empty without an alert. */
    public static String of(Context c, Alert alert, RadarState state) {
        if (alert.level == AlertLevel.NONE) return "";
        String what = brief(c, alert, state);
        return c.getString(alert.level == AlertLevel.DANGER ? R.string.alert_danger
                : alert.level == AlertLevel.WARNING ? R.string.alert_warning : R.string.alert_notice, what);
    }

    /** "Person, rear"; empty without an alert. Only where the level is shown in another way. */
    public static String brief(Context c, Alert alert, RadarState state) {
        if (alert.level == AlertLevel.NONE) return "";
        String what = c.getString(alert.kind == null ? of(alert.feature) : of(alert.kind));
        SourceView s = state.source(alert.sourceId);
        return s == null ? what : c.getString(R.string.alert_at, what, c.getString(of(s.config.place)));
    }

    public static String of(Context c, FeatureStatus s) {
        String text = whole(c, s);
        if (s.missing.isEmpty()) return text;
        String missing = places(c, s.missing);
        return s.reason == Reason.NONE ? c.getString(R.string.status_partly, places(c, s.watched), missing)
                : c.getString(R.string.status_not_watched, text, missing);
    }

    private static String places(Context c, Iterable<Place> places) {
        StringBuilder out = new StringBuilder();
        for (Place p : places) out.append(out.length() == 0 ? "" : ", ").append(c.getString(of(p)));
        return out.toString();
    }

    private static String whole(Context c, FeatureStatus s) {
        if (s.reason == Reason.WAITS_FOR_SPEED) return c.getString(R.string.reason_waits_speed);
        if (s.reason == Reason.WAITS_FOR_REVERSING) return c.getString(R.string.reason_waits_reversing);
        if (s.reason == Reason.WAITS_FOR_LINES) return c.getString(R.string.reason_waits_lines);
        if (s.reason == Reason.TOO_SLOW) return c.getString(R.string.reason_too_slow);
        switch (s.state) {
            case WORKING: return c.getString(R.string.status_working);
            case NEEDS_SETUP: return c.getString(R.string.status_needs_setup, c.getString(of(s.reason)));
            case NOT_POSSIBLE: return c.getString(R.string.status_not_possible, c.getString(of(s.reason)));
            default: return c.getString(R.string.status_stopped, c.getString(of(s.reason)));
        }
    }

    private static int of(Reason r) {
        switch (r) {
            case NOT_BUILT: return R.string.reason_not_built;
            case NO_MODEL: return R.string.reason_no_model;
            case NO_VIEW: return R.string.reason_no_view;
            case VIEW_NOT_CHECKED: return R.string.reason_not_checked;
            case LINES_MISSING: return R.string.reason_lines;
            case SWITCHED_OFF: return R.string.reason_off;
            case NOT_RUNNING: return R.string.reason_not_running;
            case STARTING: return R.string.reason_starting;
            case NO_PICTURE: return R.string.reason_no_picture;
            case NO_SPEED: return R.string.reason_no_speed;
            case WAITS_FOR_SPEED: return R.string.reason_waits_speed;
            case WAITS_FOR_REVERSING: return R.string.reason_waits_reversing;
            case WAITS_FOR_LINES: return R.string.reason_waits_lines;
            case TOO_SLOW: return R.string.reason_too_slow;
            case ENDED_THE_APP: return R.string.reason_ended_the_app;
            default: return R.string.reason_failed;
        }
    }

    /** "Front: not watched". Not for a watched side: nothing is said about it, because it could sound like "nothing there". */
    public static String side(Context c, Place p, Watch w) {
        return begin(c.getString(w == Watch.PARTLY ? R.string.side_partly : w == Watch.STARTING ? R.string.side_starting
                : R.string.side_not, c.getString(of(p))));
    }

    public static int brief(Watch w) {
        return w == Watch.PARTLY ? R.string.watch_partly : w == Watch.STARTING ? R.string.watch_starting : R.string.watch_not;
    }

    /** The one line about the state while Radar runs. It says "running" only when all four sides are watched. */
    public static String title(Context c, Watched w) {
        switch (w.title()) {
            case RUNNING: return c.getString(R.string.title_running);
            case STARTING: return c.getString(R.string.title_starting);
            case PARTLY: return c.getString(R.string.title_partly, places(c, w.named()));
            case NOT: return c.getString(R.string.title_not, places(c, w.named()));
            case ONLY: return c.getString(R.string.title_only, places(c, w.named()));
            case NO_SIDE: return c.getString(R.string.title_no_side);
            default: return c.getString(R.string.title_no_pictures);
        }
    }

    /**
     * What helps when there is no picture at all, for example the stick of the recorder. Empty when that is not sure. Other
     * reasons stand only on the page of the cameras.
     */
    public static String help(Context c, RadarState s) {
        SourceView v = Watched.same(s.sources);
        return v == null || Watch.of(false, v.banner) != Watch.NOT ? "" : c.getString(of(v));
    }

    /** "Rear: Detection is starting". */
    public static String at(Context c, SourceView v, String text) {
        return begin(c.getString(R.string.main_source_state, c.getString(of(v.config.place)), text));
    }

    /** For the begin of a line. */
    public static String begin(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    public static int of(FeatureId f) {
        switch (f) {
            case CLOSE_OBJECTS: return R.string.feature_close_objects;
            case CROSS_TRAFFIC: return R.string.feature_cross_traffic;
            case CLOSING_IN: return R.string.feature_closing_in;
            case DOOR_OPENING: return R.string.feature_door_opening;
            case BLIND_SPOT: return R.string.feature_blind_spot;
            case LOW_OBSTACLE: return R.string.feature_low_obstacle;
            case MOVED_NEAR: return R.string.feature_moved_near;
            case LANE_LEAVING: return R.string.feature_lane_leaving;
            case TOO_CLOSE: return R.string.feature_too_close;
            case AHEAD_DROVE_OFF: return R.string.feature_ahead_drove_off;
            case TIRED_DRIVER: return R.string.feature_tired_driver;
            case PICTURE_LOST: return R.string.feature_picture_lost;
            default: return R.string.feature_lens;
        }
    }

    public static int of(Place p) {
        switch (p) {
            case FRONT: return R.string.place_front;
            case REAR: return R.string.place_rear;
            case LEFT: return R.string.place_left;
            case RIGHT: return R.string.place_right;
            case TOP: return R.string.place_top;
            default: return R.string.place_inside;
        }
    }

    /** The state of a source, without its alert. */
    public static int of(SourceView s) {
        if (s.config.isRecorder()) {
            switch (s.banner) {
                case OPENING: return R.string.state_recorder_opening;
                case CAMERA_BLOCKED: return R.string.state_recorder_files;
                case CAMERA_FAILED: return R.string.state_recorder_failed;
                case CAMERA_STOPPED: return R.string.state_recorder_still;
                case SOURCE_UNAVAILABLE: return R.string.state_recorder_unknown;
                default: break;
            }
        } else if (s.config.isScreen()) {
            switch (s.banner) {
                case OPENING: return R.string.state_screen_opening;
                case CAMERA_BLOCKED: return R.string.state_screen_black;
                case CAMERA_FAILED: return R.string.state_screen_failed;
                case CAMERA_STOPPED: return R.string.state_screen_still;
                default: break;
            }
        }
        switch (s.banner) {
            case OPENING: return R.string.state_opening;
            case RESTING: return R.string.state_resting;
            case NO_CAMERA: return R.string.state_no_camera;
            case CAMERA_IN_USE: return R.string.state_in_use;
            case CAMERA_LOST: return R.string.state_lost;
            case CAMERA_LIMIT: return R.string.state_limit;
            case CAMERA_PAUSED: return R.string.state_paused;
            case CAMERA_BLOCKED: return R.string.state_blocked;
            case CAMERA_FAILED: return R.string.state_failed;
            case CAMERA_STOPPED: return R.string.state_frozen;
            case CAMERA_GUARDED: return R.string.state_guarded;
            case NO_STICK: return R.string.state_no_stick;
            case NOT_RECORDING: return R.string.state_not_recording;
            case SCREEN_AWAY: return R.string.state_screen_away;
            case ASK_SCREEN: return R.string.state_ask_screen;
            case SOURCE_UNAVAILABLE: return R.string.state_unavailable;
            case SCREEN_TAKEN: return R.string.state_screen_taken;
            case NOT_AVAILABLE: return R.string.state_not_available;
            case DETECTION_OFF: return R.string.state_detection_off;
            case STARTING: return R.string.state_starting;
            case STOPPED: return R.string.state_stopped;
            case TOO_SLOW: return R.string.state_too_slow;
            default: return R.string.state_watching;
        }
    }

    /** The same as {@link #of(SourceView)} in one or two words, for small pictures. */
    public static int brief(Banner b) {
        switch (b) {
            case OPENING: return R.string.brief_opening;
            case RESTING: return R.string.brief_resting;
            case NO_CAMERA: return R.string.brief_no_camera;
            case CAMERA_IN_USE: return R.string.brief_in_use;
            case CAMERA_LOST: return R.string.brief_lost;
            case CAMERA_LIMIT: return R.string.brief_limit;
            case CAMERA_PAUSED: return R.string.brief_paused;
            case CAMERA_BLOCKED: return R.string.brief_blocked;
            case CAMERA_FAILED: return R.string.brief_failed;
            case CAMERA_STOPPED: return R.string.brief_frozen;
            case CAMERA_GUARDED: return R.string.brief_guarded;
            case NO_STICK: return R.string.brief_no_stick;
            case NOT_RECORDING: return R.string.brief_not_recording;
            case SCREEN_AWAY: return R.string.brief_screen_away;
            case ASK_SCREEN: return R.string.brief_ask_screen;
            case SCREEN_TAKEN: return R.string.brief_screen_taken;
            case SOURCE_UNAVAILABLE: return R.string.brief_unavailable;
            case NOT_AVAILABLE: return R.string.brief_not_available;
            case DETECTION_OFF: return R.string.brief_detection_off;
            case STARTING: return R.string.brief_starting;
            case STOPPED: return R.string.brief_stopped;
            case TOO_SLOW: return R.string.brief_too_slow;
            default: return R.string.brief_watching;
        }
    }

    public static int of(Kind kind) {
        switch (kind) {
            case PERSON: return R.string.kind_person;
            case BICYCLE: return R.string.kind_bicycle;
            case CAR: return R.string.kind_car;
            case MOTORCYCLE: return R.string.kind_motorcycle;
            case BUS: return R.string.kind_bus;
            case TRUCK: return R.string.kind_truck;
            case TRAIN: return R.string.kind_train;
            case DOG: return R.string.kind_dog;
            case CAT: return R.string.kind_cat;
            case COW: return R.string.kind_cow;
            case ELEPHANT: return R.string.kind_elephant;
            case HORSE: return R.string.kind_horse;
            case SHEEP: return R.string.kind_sheep;
            case VEHICLE: case VEHICLE_OR_CYCLE: return R.string.kind_vehicle;
            case VAN: return R.string.kind_van;
            case THREE_WHEELER: return R.string.kind_three_wheeler;
            case ANIMAL: return R.string.kind_animal;
            case TRAFFIC_LIGHT: return R.string.kind_traffic_light;
            case STOP_SIGN: return R.string.kind_stop_sign;
            case ROAD_SIGN: return R.string.kind_road_sign;
            case CONE: return R.string.kind_cone;
            case POLE: return R.string.kind_pole;
            case KERB: return R.string.kind_kerb;
            case BARRIER: return R.string.kind_barrier;
            case POTHOLE: return R.string.kind_pothole;
            case SPEED_HUMP: return R.string.kind_speed_hump;
            default: return R.string.kind_object;
        }
    }
}
