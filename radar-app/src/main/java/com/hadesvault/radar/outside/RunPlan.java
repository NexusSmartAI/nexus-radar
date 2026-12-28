/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

/** What Android allows the foreground service to do. Plain rules, so that every Android version can be tested. */
final class RunPlan {
    // The values of ServiceInfo.FOREGROUND_SERVICE_TYPE_...
    static final int PROJECTION = 0x20;
    static final int LOCATION = 0x08;
    static final int CAMERA = 0x40;

    /** How "start with the car" works. */
    enum CarStart { NOTHING, DIRECT, ASK }

    private RunPlan() {
    }

    /**
     * Types for startForeground from Android 10 (29) on; before that there are none.
     *
     * @param screen Android's question about screen capture was answered with yes for this run
     */
    static int types(int sdk, boolean camera, boolean location, boolean screen) {
        if (sdk < 29) return 0;
        int t = 0;
        if (camera && sdk >= 30) t |= CAMERA; // The camera type exists since Android 11.
        if (location) t |= LOCATION;
        if (screen) t |= PROJECTION;
        return t;
    }

    /**
     * Whether a start makes sense and is allowed.
     *
     * @param cameras  a camera is chosen
     * @param parts    a part of the screen is chosen
     * @param granted  the camera permission
     */
    static boolean canStart(int sdk, boolean cameras, boolean parts, boolean granted, int types) {
        if (!(cameras && granted) && !parts) return false;
        return sdk < 34 || types != 0; // Android 14 ends an app that shows such a service without a type.
    }

    /**
     * After the player has started, or when a launcher asks for it. Both only if the owner has switched it on and has tested
     * the reversing camera. From Android 11 on a service started in the background gets no camera, so the user has
     * to tap a notification. A part of the screen always needs Android's question, so alone it cannot start.
     */
    static CarStart withCar(int sdk, boolean wanted, boolean reverseChecked, boolean noticeRead, boolean cameras,
            boolean granted, boolean notifications) {
        if (!wanted || !reverseChecked || !noticeRead || !cameras || !granted) return CarStart.NOTHING;
        if (sdk < 30) return CarStart.DIRECT;
        return notifications ? CarStart.ASK : CarStart.NOTHING;
    }
}
