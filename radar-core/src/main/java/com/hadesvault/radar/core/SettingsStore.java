/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Map;

/** Keeps the options in the app's private preferences. */
public final class SettingsStore {
    private SettingsStore() {
    }

    public static RadarSettings read(Context c) {
        return RadarSettings.from(prefs(c).getAll());
    }

    public static void write(Context c, RadarSettings o) {
        SharedPreferences.Editor e = prefs(c).edit().clear(); // Values that are no longer in the map go away.
        for (Map.Entry<String, Object> x : o.toMap().entrySet()) {
            Object v = x.getValue();
            if (v instanceof Boolean) e.putBoolean(x.getKey(), (Boolean) v);
            else if (v instanceof Integer) e.putInt(x.getKey(), (Integer) v);
            else e.putString(x.getKey(), (String) v);
        }
        e.apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("radar", Context.MODE_PRIVATE);
    }
}
