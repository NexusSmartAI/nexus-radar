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

    /** Stops Radar, also its notification. Starting is only possible inside Radar's own screens. */
    oneway void stopRadar() = 4;
}
