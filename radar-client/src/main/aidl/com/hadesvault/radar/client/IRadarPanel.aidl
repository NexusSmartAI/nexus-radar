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

    /** The surface has a new size. */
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
}
