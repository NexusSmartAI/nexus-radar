/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.feature;

/**
 * Every limit that decides whether and when Radar warns. First estimates: they were never measured in a car.
 * Speeds are km/h. Sizes, places and areas are shares of the picture, 0 to 1. Growth is described at Track.growth; its
 * inverse is about the time in seconds until the object is reached. Brightness goes from 0 to 255.
 * Where both was possible, a value was chosen that rather stays silent: false alarms make people switch a warning off.
 */
public final class Thresholds {
    // Speed ranges of the features.
    /** GPS shows a few km/h also for a standing car. */
    public static final int STANDING_MAX = 3;
    public static final int REVERSE_MAX = 10;
    public static final int SLOW_MAX = 15;
    /** Things near the car are looked at up to this speed, and from CLOSING_MIN on also how fast one comes near: no speed without both. */
    public static final int CLOSE_MAX = 22;
    public static final int BESIDE_MIN = 20;
    public static final int CLOSING_MIN = 18;
    /** With places in metres, and with the drawn lines. */
    public static final int GAP_MIN = 20;
    public static final int GAP_LINES_MIN = 40;
    public static final int LANE_MIN = 60;
    public static final int DRIVER_MIN = 20;
    public static final int ANY = 1000;

    // Speed from GPS: SpeedFilter.
    /** Without a new position the speed is unknown after this time. */
    public static final long SPEED_OLD_MS = 3000;
    /** Worse positions say nothing about the speed. Metres. */
    public static final float SPEED_MAX_RADIUS = 50;
    /** Worse speeds are not used. km/h. */
    public static final float SPEED_MAX_ERROR = 10;
    /** A car does not change its speed faster, in km/h per second; a single such value is a GPS fault. */
    public static final float SPEED_MAX_JUMP = 45;

    // Things close to the car: AlertRules.
    public static final float BIG = 0.55f;
    public static final float MEDIUM = 0.3f;
    public static final float FAST_GROWTH = 0.6f;
    public static final float SLOW_GROWTH = 0.25f;
    /** Too little for an alert by itself: boxes shake as much. */
    public static final float SOME_GROWTH = 0.1f;

    // The same with places in metres: InMetres. Seconds until both touch, and the braking in m/s2 that this needs; a usual stop
    // behind another car needs about 1.
    public static final float TOUCH_S = 2, TOUCH_VULNERABLE_S = 3;
    public static final float TOUCH_BRAKE = 1.5f;
    public static final float TOUCH_NOW_S = 0.8f, TOUCH_BRAKE_NOW = 3;
    /** Metres between the moving car and a vehicle beside it. Less is not measured well enough. */
    public static final float TOUCHES_M = 0.3f;
    /** The same for one that was seen only once, so that nobody knows how it moves, and for a narrow one in the next lane. */
    public static final float NEW_M = 1.1f;
    /**
     * And while the own car drives for one that can be a two-wheeler, although it is called a vehicle: its box is at the most so many
     * times as wide as it is high, before or behind the car and on a side, where it is seen in its length.
     */
    public static final float NEW_NARROW_M = 3, NARROW = 1.1f, NARROW_SIDE = 2;
    /** Metres to a person or a two-wheeler: in the way or while the car moves, and beside the standing car. */
    public static final float NEAR_IN_WAY_M = 2, NEAR_BESIDE_M = 1;

    // Closing in fast: ClosingIn. The braking (m/s2) that would be needed if the thing ahead stood still.
    // Ordinary braking for a queue is about 2 to 3, an emergency stop on a dry road about 8.
    public static final float BRAKE_WARNING = 3.5f;
    public static final float BRAKE_DANGER = 5.5f;
    /** Seconds until it is reached. More than the first is never reported; less than the second always is. */
    public static final float REACH_MAX_S = 3f;
    public static final float REACH_DANGER_S = 0.8f;
    /** For people, animals and cycles the braking counts so much more. */
    public static final float VULNERABLE_FACTOR = 1.25f;
    /** In smaller boxes the shaking of the edges is stronger than real growth. */
    public static final float CLOSING_MIN_SIZE = 0.06f;
    public static final long CLOSING_HOLD_MS = 250;

    // Too close behind: TooClose. Time gaps in seconds, a rough estimate from the drawn lines.
    public static final float GAP_LOW_S = 0.9f;
    public static final float GAP_VERY_LOW_S = 0.5f;
    /** Nearer to the horizon one picture row means too many metres. */
    public static final float GAP_MIN_BELOW_HORIZON = 0.03f;
    public static final long GAP_HOLD_MS = 1500;
    /** The same with places in metres, and where each of them ends again: between the two nothing changes. */
    public static final float GAP_CAREFUL_S = 1f, GAP_CAREFUL_END_S = 1.15f;
    public static final float GAP_DANGER_S = 0.5f, GAP_DANGER_END_S = 0.6f;
    /** Metres: what is farther away is not measured well enough to begin, and to stay. */
    public static final float GAP_FAR_M = 10, GAP_FAR_END_M = 11.5f;
    /** Metres from the middle of the own way to its middle: with more it drives in the next lane, or is passed. */
    public static final float GAP_ASIDE_M = 1.1f, GAP_ASIDE_END_M = 1.4f;
    /** Metres along and aside: a new number so near to the place of the last look is the same vehicle. */
    public static final float GAP_SAME_M = 1.5f, GAP_SAME_ASIDE_M = 0.7f;

    // Crossing traffic: CrossTraffic. Sideways speed in picture widths per second, without the turning of the own car.
    public static final float CROSS_MIN_SPEED = 0.08f;
    public static final float CROSS_MIN_SIZE = 0.08f;
    /** Seconds until it reaches the watched zone. */
    public static final float CROSS_WARNING_S = 3f;
    public static final float CROSS_DANGER_S = 1f;
    public static final long CROSS_HOLD_MS = 300;

    // From behind, before a door is opened: DoorOpening.
    public static final float DOOR_MIN_GROWTH = 0.15f;
    public static final float DOOR_MIN_SIZE = 0.08f;
    public static final long DOOR_HOLD_MS = 400;

    // Vehicle beside: BlindSpot.
    /** Parked and oncoming vehicles go through a side picture faster than this, in widths per second. */
    public static final float BESIDE_MAX_SPEED = 0.25f;
    public static final long BESIDE_HOLD_MS = 1000;

    // The vehicle ahead drove off: AheadDroveOff.
    public static final float AHEAD_MIN_SIZE = 0.2f;
    /** So long it must have stood there with nearly the same size. */
    public static final long AHEAD_STOOD_MS = 3000;
    public static final float AHEAD_STEADY = 0.1f;
    /** Its size compared with the size while standing. */
    public static final float AHEAD_GONE_SIZE = 0.7f;
    public static final long AHEAD_SHOW_MS = 5000;

    // Low obstacle: LowObstacle.
    /** The lower edge is deeper in the picture, so it is near. */
    public static final float LOW_NEAR_ROW = 0.75f;
    public static final long LOW_HOLD_MS = 500;

    // Movement near the standing car: MovementFinder and MovedNear. A cell has 4 x 4 of the 320 x 180 picture points.
    /** Smallest change of a cell. */
    public static final float MOVE_MIN_CHANGE = 9;
    /** A cell that always flickers so much (average) must change this many times more. */
    public static final float MOVE_NOISE_FACTOR = 5;
    public static final float MOVE_MIN_AREA = 0.01f;
    /** With more change the light, the camera or the own car changed. */
    public static final float MOVE_MAX_AREA = 0.45f;
    public static final long MOVE_LEARN_MS = 1500;
    public static final int MOVE_LEARN_PICTURES = 8;
    public static final long MOVE_HOLD_MS = 500;
    /** Way of the changed area before it counts as something that moves; light spots and drops on the lens stay. */
    public static final float MOVE_MIN_WAY = 0.04f;
    /** Afterwards it may stand still so long before the report ends. */
    public static final long MOVE_STILL_MS = 3000;
    /** Below this similarity to the picture before, a changed area is more than light or shadow. */
    public static final float MOVE_LIGHT_LIKENESS = 0.85f;
    /** Soft borders belong to light; things have hard ones. Change at the border compared with the change inside. */
    public static final float MOVE_MIN_EDGE = 0.6f;
    /** Near the car: large and reaching far down. */
    public static final float MOVE_NEAR_AREA = 0.06f;
    public static final float MOVE_NEAR_ROW = 0.75f;
    public static final long MOVE_LOUD_MS = 4000;
    /** A tone is possible again only after so much time without movement, so a busy street does not beep all the time. */
    public static final long MOVE_QUIET_MS = 30_000;

    // Leaving the lane: LaneFinder and LaneLeaving.
    /** How much brighter than the road a line is. */
    public static final int LANE_MIN_CONTRAST = 14;
    /** Share of the picture rows in which a line must be seen; broken lines have gaps. */
    public static final float LANE_MIN_ROWS = 0.3f;
    /** Place of the camera between the lines: 0 on the left one, 1 on the right one. */
    public static final float LANE_EDGE = 0.2f;
    public static final float LANE_MIDDLE = 0.3f;
    /** So long the car must have been in the middle of a well visible lane before the feature warns. */
    public static final long LANE_LEARN_MS = 2000;
    public static final float LANE_STEADY_WIDTH = 0.2f;
    public static final long LANE_HOLD_MS = 300;
    /** Without seeing the lines so long everything starts again. */
    public static final long LANE_LOST_MS = 1000;
    public static final long LANE_SHOW_MS = 1500;

    // Lens: LensCheck and Lens.
    /** Average, and brightness of the brighter points (95 %), of a picture that is too dark. */
    public static final int LENS_DARK_MEAN = 18;
    public static final int LENS_DARK_BRIGHT = 40;
    /** Smallest spread of the brightness of a picture that shows anything. */
    public static final float LENS_FLAT = 5;
    /** Share of full white in the lower part. The sky may be white. */
    public static final float LENS_WHITE_SHARE = 0.3f;
    public static final int LENS_WHITE = 250;
    /** Blurred: clear light and dark areas, but nowhere an edge. */
    public static final float LENS_BLUR_SPREAD = 20;
    public static final int LENS_BLUR_EDGE = 6;
    public static final long LENS_HOLD_MS = 5000;
    public static final long LENS_BLUR_HOLD_MS = 20_000;
    public static final long LENS_END_MS = 2000;

    // Picture frozen or camera lost: FrozenWatch and PictureLost.
    /** While driving faster than REVERSE_MAX, nearly the same picture for so long. */
    public static final long FROZEN_DRIVING_MS = 2500;
    public static final float FROZEN_DRIVING_SHARE = 0.005f;
    /** Exactly the same picture for so long while the car moves or the driver has chosen reversing. */
    public static final long FROZEN_MOVING_MS = 1500;
    /** The same while standing or without a known speed; real cameras always have a little noise. */
    public static final long FROZEN_MS = 10_000;
    public static final int FROZEN_PICTURES = 6;
    /** While driving, a loss is a warning for so long and then a silent notice. */
    public static final long LOST_LOUD_MS = 6000;

    // Alerts: Arbiter.
    /** A level stays this long, so that the border does not flicker. */
    public static final long HOLD_MS = 700;
    public static final long WARNING_GAP_MS = 8000;
    public static final long DANGER_GAP_MS = 3000;
    public static final long ESCALATION_GAP_MS = 600;
    /** Tones for one lasting danger: the first and so many more. */
    public static final int MAX_REPEATS = 2;
    /** A warning about the same thing sounds again only after a calm time, not when its level just flickers. */
    public static final long CALM_MS = 3000;
    /** The tone of a quiet danger comes again after the calm time without any quiet alert, or after this time without a red one. */
    public static final long QUIET_AGAIN_MS = 30_000;

    private Thresholds() {
    }
}
