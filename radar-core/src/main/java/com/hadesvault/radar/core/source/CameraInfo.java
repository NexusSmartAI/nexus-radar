/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

/** What the app needs to know about one camera. */
public final class CameraInfo {
    public enum Side { BACK, FRONT, EXTERNAL }

    public final String id;
    public final Side side;
    public final int sensorTurn;
    public final boolean videoFocus;
    /** Pairs of width and height. */
    public final int[] previewSizes;
    public final int[] frameSizes;
    /** Pairs of lowest and highest pictures per second, as Android writes them; empty when not known. */
    public final int[] rates;

    public CameraInfo(String id, Side side, int sensorTurn, boolean videoFocus, int[] previewSizes, int[] frameSizes) {
        this(id, side, sensorTurn, videoFocus, previewSizes, frameSizes, new int[0]);
    }

    public CameraInfo(String id, Side side, int sensorTurn, boolean videoFocus, int[] previewSizes, int[] frameSizes,
            int[] rates) {
        this.id = id;
        this.side = side;
        this.sensorTurn = sensorTurn;
        this.videoFocus = videoFocus;
        this.previewSizes = previewSizes;
        this.frameSizes = frameSizes;
        this.rates = rates;
    }
}
