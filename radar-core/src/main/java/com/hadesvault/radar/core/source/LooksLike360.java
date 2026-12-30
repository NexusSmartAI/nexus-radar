/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import android.content.Context;
import android.content.pm.ApplicationInfo;

import java.util.Locale;

/**
 * Looks for an app of the player whose name sounds like a 360 app. Only names of packages, only apps that came with the
 * player, and only when the owner wants to use cameras. From Android 11 on it sees only apps with an icon. So no find proves
 * nothing; a find closes the cameras. Any thread.
 */
final class LooksLike360 {
    private static final String[] WORDS = {"360", "avm", "panoram", "aroundview", "around_view", "surround", "birdview",
            "birdeye", "quanjing"};
    /** A maker of browsers and cleaning apps with that number in its name. */
    private static final String OTHER = "com.qihoo";

    private static volatile Boolean found;

    private LooksLike360() {
    }

    /** Looks once in each run of the app. */
    static boolean any(Context c) {
        Boolean known = found;
        if (known != null) return known;
        boolean now = false;
        try {
            for (ApplicationInfo a : c.getPackageManager().getInstalledApplications(0)) {
                boolean ofPlayer = (a.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
                now |= ofPlayer && like(a.packageName);
            }
        } catch (RuntimeException e) {
            return true; // Android did not answer. In doubt the cameras stay closed; the next time it looks again.
        }
        found = now;
        return now;
    }

    static boolean like(String app) {
        String name = app.toLowerCase(Locale.ROOT);
        if (name.startsWith(OTHER)) return false;
        for (String w : WORDS) if (name.contains(w)) return true;
        return false;
    }
}
