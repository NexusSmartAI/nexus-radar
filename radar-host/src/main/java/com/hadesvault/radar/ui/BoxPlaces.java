/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import com.hadesvault.radar.core.Scene;

/**
 * Where the boxes stand on the picture that is drawn now. Only the engine moves them, with each picture that it looks through,
 * so that this page, the car from above and the panel show the same. Here a place only gets old: when nothing new has come for
 * a while its box gets paler and then vanishes. Main thread; takes no memory after the start.
 */
final class BoxPlaces {
    /** An older place says nothing about the present picture. */
    static final long LATE_MS = 1000;
    /** From this age on the box gets paler. */
    static final long PALE_MS = 500;
    private static final float PALEST = 0.4f;

    private final Scene scene = new Scene();

    /** The objects as they are known now; read only. */
    Scene scene() {
        return scene;
    }

    /** Another view: nothing of the old one counts. */
    void clear() {
        scene.clear();
        scene.placedMs = 0;
    }

    /** @return true when there is something to draw or to take away */
    boolean take(Scene from) {
        int before = scene.count;
        from.copyTo(scene);
        return scene.count > 0 || before > 0;
    }

    /**
     * @param pictureMs when the drawn picture was taken
     * @return how strongly to draw the boxes, 0 to 1; 0: too old
     */
    float strength(long pictureMs) {
        long age = pictureMs - scene.placedMs;
        // The picture can also be a bit older than the places, when the screen is slow.
        if (Math.abs(age) > LATE_MS) return 0;
        return age <= PALE_MS ? 1 : 1 - (1 - PALEST) * (age - PALE_MS) / (LATE_MS - PALE_MS);
    }
}
