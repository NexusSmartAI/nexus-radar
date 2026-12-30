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
}
