/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.client;

/** Fixed names and numbers between NexusRadar and a launcher. Values never change their meaning. */
public final class RadarContract {
    /** Version of IRadarPanel in this library. */
    public static final int VERSION = 6;
    public static final String PACKAGE = "com.hadesvault.radar";
    /** Bind the live panel with this action and PACKAGE. */
    public static final String ACTION_PANEL = "com.hadesvault.radar.action.PANEL";
    /** Open with startActivityForResult: Radar asks the user to approve the calling app. RESULT_OK means approved. */
    public static final String ACTION_APPROVE = "com.hadesvault.radar.action.APPROVE";

    /** The user has not approved this app; nothing is drawn. */
    public static final int STATE_NOT_APPROVED = 0;
    /** Radar is not running. The user starts it, or RadarPanel.startRadar() when the user has allowed that in Radar. */
    public static final int STATE_STOPPED = 1;
    /** Live pictures are drawn. */
    public static final int STATE_LIVE = 2;
    /** Radar runs, but there is no live picture now. */
    public static final int STATE_NO_PICTURE = 3;

    /**
     * Radar has closed the panel: the surface cannot be used, the size is outside of the limits, or there are too many panels.
     * Call open again after a pause.
     */
    public static final int STATE_CLOSED = 4;

    /** While Radar runs it repeats the state in about this time. Cover the picture when nothing comes for 3 seconds. */
    public static final long REPEAT_MS = 1000;

    /** Limits for a surface, in pixels. About 800x480 is enough: the pictures are not bigger. */
    public static final int MIN_SIDE = 64;
    public static final int MAX_SIDE = 2048;
    public static final int MAX_PIXELS = 1920 * 1200;

    /** Nothing to report. It never means that the way is clear. */
    public static final int LEVEL_NONE = 0;
    public static final int LEVEL_NOTICE = 1;
    public static final int LEVEL_WARNING = 2;
    public static final int LEVEL_DANGER = 3;

    /**
     * Whether Radar recognises people, animals and vehicles in the live pictures. Say so when it does not: a picture without
     * boxes looks like "nothing there". Radar also writes it on the picture.
     */
    public static final int DETECTION_NOT_AVAILABLE = 0;
    public static final int DETECTION_STARTING = 1;
    public static final int DETECTION_RUNNING = 2;
    /** At least one live picture is not looked at any more. */
    public static final int DETECTION_STOPPED = 3;

    /** No camera and no part of the screen has been chosen in Radar yet, so it cannot be started. */
    public static final int SET_UP_NEEDED = 0;
    public static final int SET_UP_DONE = 1;
    /** Set up, but nobody has read yet what Radar cannot do. Open Radar: it shows that first. Until then it does not start. */
    public static final int SET_UP_NOTICE = 2;

    /** Where the thing of a warning is. UNKNOWN also for a view from above. */
    public static final int SIDE_UNKNOWN = 0;
    public static final int SIDE_FRONT = 1;
    public static final int SIDE_REAR = 2;
    public static final int SIDE_LEFT = 3;
    public static final int SIDE_RIGHT = 4;

    /** Whether Radar looks at a side of the car. UNKNOWN while it does not run. Take a value that you do not know for UNKNOWN. */
    public static final int WATCH_UNKNOWN = 0;
    public static final int WATCH_STARTING = 1;
    /** One of two cameras of the side is not watched. */
    public static final int WATCH_PARTLY = 2;
    /** Radar looks there. It never means that nothing is there. */
    public static final int WATCH_YES = 3;
    public static final int WATCH_NOT = 4;

    private RadarContract() {
    }
}
