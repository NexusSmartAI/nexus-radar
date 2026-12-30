/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.function.Predicate;

/**
 * Whether Android lets Radar read the videos of another app by their path. Each Android version has its own permission for it:
 * up to 12 one for all files, from 13 on one for videos. From 14 on the user can also allow only some videos that he picks;
 * the newest one is never among them, so that is not enough. Any thread, any process.
 */
public enum VideoAccess {
    NONE,
    /** Only picked videos. */
    SOME,
    ALL;

    private static final String FILES = "android.permission.READ_EXTERNAL_STORAGE";
    private static final String VIDEO = "android.permission.READ_MEDIA_VIDEO";
    private static final String PICKED = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED";

    public static VideoAccess of(Context c) {
        return of(Build.VERSION.SDK_INT, p -> c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED);
    }

    static VideoAccess of(int sdk, Predicate<String> granted) {
        if (granted.test(needed(sdk))) return ALL;
        return sdk >= 34 && granted.test(PICKED) ? SOME : NONE;
    }

    /** The one that must be granted. */
    public static String needed(int sdk) {
        return sdk < 33 ? FILES : VIDEO;
    }

    /**
     * All that is asked for together, the needed one last. The other one must be in the manifest as well: without it Android 14
     * calls the needed one granted for a while when the user has only picked some videos.
     */
    public static String[] question(int sdk) {
        return sdk < 34 ? new String[]{needed(sdk)} : new String[]{PICKED, VIDEO};
    }
}
