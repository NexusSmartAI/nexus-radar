/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.client;

/** Radar calls the app that shows the panel. Values are in RadarContract. */
oneway interface IRadarPanelEvents {
    /** @param state RadarContract.STATE_... */
    void onState(int state) = 0;

    /**
     * @param level RadarContract.LEVEL_...
     * @param text  short text in the language of Radar, empty with LEVEL_NONE
     */
    void onAlert(int level, String text) = 1;

    /**
     * Since version 2. Whether people, animals and vehicles can be recognised in the live pictures.
     *
     * @param detection RadarContract.DETECTION_...
     */
    void onDetection(int detection) = 2;

    /**
     * Since version 4. Whether anything is chosen that Radar can watch. Comes before the first state and after each change.
     *
     * @param setUp RadarContract.SET_UP_...
     */
    void onSetUp(int setUp) = 3;

    /**
     * Since version 5, only after watch(). Repeated at least each second while a warning stands, so that its end is noticed also
     * when Radar hangs.
     *
     * @param side  RadarContract.SIDE_..., seen from the own car
     * @param level RadarContract.LEVEL_...; LEVEL_NONE ends the warning
     * @param text  as in onAlert()
     */
    void onWarning(int side, int level, String text) = 4;

    /** Since version 5, only after watch(): whether Radar makes sounds. Comes at once and after each change. */
    void onSound(boolean on) = 5;

    /**
     * Since version 6, only after watch(): whether Radar looks at the sides of the car, as its own picture shows it. Comes at once
     * and after each change, and is repeated at least each second while Radar runs, so that also a Radar that hangs is noticed.
     * Each value is one of RadarContract.WATCH_...
     */
    void onWatched(int front, int rear, int left, int right) = 6;
}
