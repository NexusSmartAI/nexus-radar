/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import android.content.Context;
import android.content.pm.PackageManager;

import com.hadesvault.radar.core.car.PlayerProps;

import java.util.function.Predicate;

/**
 * The 360 app of the maker of the player. It holds a camera all the time and also records. When another app opens a camera
 * beside it, the camera service of the first tested player ends, and with it the 360 picture and the recording. This is the
 * one rule for "a player with a 360 app of its maker", also for a launcher that Radar is built into. Any thread, any process.
 */
public final class MakerApp {
    /** Add the names of other makers here, and in the manifest under queries. */
    private static final String[] KNOWN = {"com.baony.avm360"};
    /** Where players write the name of their 360 app. */
    private static final String[] PROPERTIES = {"sys.vendor.xy360.apppkg"};

    private static volatile String found;

    private MakerApp() {
    }

    /** @return its package, or null when this player has none that is known */
    public static String find(Context c) {
        String known = found;
        if (known != null) return known; // It is part of the player and does not go away.
        String name = choose(byProperty(), app -> installed(c, app));
        if (name != null) found = name;
        return name;
    }

    /** @param told what the player says itself, or null. It counts first, because it also names apps that are not known here */
    static String choose(String told, Predicate<String> installed) {
        if (told != null && !told.trim().isEmpty()) return told.trim();
        for (String app : KNOWN) if (installed.test(app)) return app;
        return null;
    }

    /** No public way to read them. Without it the names of the known apps are left. */
    private static String byProperty() {
        for (String p : PROPERTIES) {
            String v = PlayerProps.get(p);
            if (!v.isEmpty()) return v;
        }
        return null;
    }

    private static boolean installed(Context c, String name) {
        try {
            c.getPackageManager().getPackageInfo(name, 0);
            return true;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return false;
        }
    }
}
