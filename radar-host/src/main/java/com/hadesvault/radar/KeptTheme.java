/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar;

import android.content.Context;

/**
 * The name of the theme that the launcher has told last, or that was chosen in the separate app. It is kept, because the
 * drawing and the pages can be shown without the launcher. Null until one is known: then the first theme counts.
 */
public final class KeptTheme {
    private static final String FILE = "radar_ui", KEY = "theme";

    private KeptTheme() {
    }

    /** Any thread. Cheap after the first time, because Android keeps the file in memory. */
    public static String of(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null);
    }

    /** @return whether it is another one than before */
    public static boolean keep(Context c, String name) {
        if (name == null || name.equals(of(c))) return false;
        c.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, name).apply();
        return true;
    }
}
