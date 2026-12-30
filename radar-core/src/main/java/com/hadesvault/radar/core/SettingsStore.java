/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import com.hadesvault.radar.core.source.MakerApp;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Map;

/** Keeps the options in the app's private preferences. */
public final class SettingsStore {
    private SettingsStore() {
    }

    /** Also sets up by itself what this player allows, see {@link AutoSetUp}, and saves that. */
    public static synchronized RadarSettings read(Context c) {
        RadarSettings s = RadarSettings.from(prefs(c).getAll());
        AutoSetUp.Done done = AutoSetUp.apply(s, MakerApp.find(c) != null);
        // Saved, so that it stays when the public edition is installed over this one.
        boolean car = c.getResources().getBoolean(R.bool.radar_measured_car) && s.inMeasuredCar();
        if (done == AutoSetUp.Done.NOTHING && !car) return s;
        write(c, s);
        if (done == AutoSetUp.Done.REPLACED) {
            // One line in the report instead of a question.
            Base.of(c).report("chosen cameras replaced by the video of the recorder", null);
            Stats.get().event("chosen_cameras_replaced_by_recorder");
        }
        return s;
    }

    public static synchronized void write(Context c, RadarSettings o) {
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
