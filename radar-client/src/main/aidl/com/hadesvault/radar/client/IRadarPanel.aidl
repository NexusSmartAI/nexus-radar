/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.client;

import android.view.Surface;
import com.hadesvault.radar.client.IRadarPanelEvents;

/**
 * The live panel. Radar checks the calling app at every call. New methods are only added at the end, and none is ever
 * removed or changed; RadarContract.VERSION grows with each addition.
 */
interface IRadarPanel {
    /** RadarContract.VERSION of the installed Radar. The only call that needs no approval. */
    int version() = 0;

    /** Radar draws the live picture and the alerts into this surface until close(). Replaces an earlier surface. */
    oneway void open(in Surface surface, int width, int height, IRadarPanelEvents events) = 1;

    /** The surface of the newest open() has a new size. */
    oneway void resize(int width, int height) = 2;

    /** Returns after Radar has stopped drawing, so that the caller can release the surface. */
    void close() = 3;

    /** Stops Radar, also its notification. */
    oneway void stopRadar() = 4;

    /**
     * Since version 3. Starts Radar if its owner has switched on "Start with the car" there and has tested the reversing
     * camera. From Android 11 on Radar can only show a notification to tap.
     *
     * @return false when the owner has not allowed it, or nothing is set up; then open Radar itself
     */
    boolean startRadar() = 5;

    /**
     * Since version 4, only for the launcher that Radar is built into; any other app gets false. Starts Radar after a tap by the
     * user, without "Start with the car". There startRadar() works only once in each start of the player.
     *
     * @return false when something is missing, for example a permission; then open the pages of Radar
     */
    boolean startNow() = 6;

    /** Since version 4, only for the launcher that Radar is built into. The colours of its pages: dark or light. */
    oneway void night(boolean on) = 7;

    /**
     * Since version 4. As close(), but only when the panel with these events is still the newest one of the app. Two screens of
     * one app follow each other without a gap, and the one that leaves must not end the panel of the one that comes.
     */
    void closeMine(IRadarPanelEvents events) = 8;

    /**
     * Since version 4, only for the launcher that Radar is built into. The camera that the launcher is about to open itself, or
     * null when it lets that camera go. Radar does not take it for another app then. It cannot be one of Radar's cameras.
     */
    oneway void ownCamera(String cameraId) = 9;

    /**
     * Since version 5, only for the launcher that Radar is built into; for any other app nothing happens. Radar tells these
     * events its warnings and its sound, without a surface and without drawing. It does not start Radar.
     */
    oneway void watch(IRadarPanelEvents events) = 10;

    /** Since version 5. Ends watch() for these events. */
    oneway void unwatch(IRadarPanelEvents events) = 11;

    /** Since version 5, only for the launcher that Radar is built into. Radar keeps it as its own setting. */
    oneway void sound(boolean on) = 12;

    /**
     * Since version 6, only for the launcher that Radar is built into: the name of its theme, such as "GRAPHITE", "DUSK" or "TEAL".
     * The drawing and the pages take its colours. The first theme stands for a name that Radar does not know.
     */
    oneway void theme(String name) = 13;
}
