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
    static final int SPECIAL = 0x40000000;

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
     * Android 14 and newer want a type for each service. Radar that only reads the recorder's video, without the speed, fits none
     * of the others.
     */
    static int orFiles(int sdk, int types, boolean recorder) {
        return sdk >= 34 && types == 0 && recorder ? SPECIAL : types;
    }

    /**
     * Whether a start makes sense and is allowed.
     *
     * @param cameras  a camera is chosen
     * @param parts    a part of the screen is chosen
     * @param recorder the video of the recorder is chosen. Without its permission Radar can say what is missing
     * @param granted  the camera permission
     */
    static boolean canStart(int sdk, boolean cameras, boolean parts, boolean recorder, boolean granted,
            int types) {
        if (!(cameras && granted) && !parts && !recorder) return false;
        return sdk < 34 || types != 0; // Android 14 ends an app that shows such a service without a type.
    }

    /** Right after the set-up. Radar never opens a camera then, because nobody has tested the reversing view with it. */
    static boolean afterSetUp(boolean withCar, boolean noticeRead, boolean recorder, boolean files) {
        return withCar && noticeRead && recorder && files;
    }

    /**
     * Radar was running when its process was ended, and nobody has tapped since. What it needs was allowed already, so only
     * Android's rules for a start in the background count: from Android 11 on such a service gets no camera and no speed,
     * and from Android 12 on it may not start at all.
     *
     * @param inFront a screen of the app is visible, so for Android it is no start in the background
     */
    static CarStart comeBack(int sdk, boolean notifications, boolean inFront) {
        if (sdk < 30 || inFront) return CarStart.DIRECT;
        return notifications ? CarStart.ASK : CarStart.NOTHING;
    }

    /**
     * After the player has started, or when a launcher asks for it. Both only if the owner has switched it on, and has tested
     * the reversing camera when Radar opens cameras. From Android 11 on a service started in the background gets no camera and
     * no speed, so the user has to tap a notification. A part of the screen always needs Android's question, so alone it cannot start.
     */
    static CarStart withCar(int sdk, boolean wanted, boolean reverseChecked, boolean noticeRead, boolean cameras,
            boolean recorder, boolean granted, boolean notifications) {
        if (!wanted || !noticeRead || cameras && !reverseChecked) return CarStart.NOTHING;
        if (!(cameras && granted) && !recorder) return CarStart.NOTHING;
        if (sdk < 30) return CarStart.DIRECT;
        return notifications ? CarStart.ASK : CarStart.NOTHING;
    }
}
