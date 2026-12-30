/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import com.hadesvault.radar.core.RadarSettings;
import com.hadesvault.radar.core.SettingsStore;
import com.hadesvault.radar.core.source.MakerApp;
import com.hadesvault.radar.core.source.SourceConfig;

import java.util.ArrayList;
import java.util.List;

/**
 * Which permissions Radar needs on this player. For its own pages, and for a launcher that asks for everything in one go.
 * It reads the settings, so not in a tight loop. Any thread.
 */
public final class RadarNeeds {
    /** From Android 13 on it does not exist any more. */
    public static final String FILES = Manifest.permission.READ_EXTERNAL_STORAGE;

    private RadarNeeds() {
    }

    /** Radar looks at the video of the player's recorder here, and opens no camera. */
    public static boolean readsRecorder(Context c) {
        // Also in a process of a launcher that never reads the settings of Radar.
        if (MakerApp.find(c) != null) return true;
        return recorder(SettingsStore.read(c)) && !cameras(SettingsStore.read(c));
    }

    /**
     * The permissions of Android that are still missing, for one question: the pictures, then the speed. Empty when nothing is
     * missing. Without the speed Radar works, but most warnings wait for it.
     */
    public static String[] missing(Context c) {
        List<String> out = new ArrayList<>();
        out.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        out.add(Manifest.permission.ACCESS_FINE_LOCATION);
        boolean recorder = readsRecorder(c);
        if (!recorder) out.add(Manifest.permission.CAMERA);
        else if (Build.VERSION.SDK_INT < 33) out.add(FILES);
        out.removeIf(p -> granted(c, p));
        return out.toArray(new String[0]);
    }

    /**
     * The permissions that Radar needs here although nobody has chosen anything yet, granted or not. For the one page of a
     * launcher that asks for everything: it never reads the settings, because they belong to the process of Radar. The
     * camera is not among them: where Radar needs one, the user chooses it first, and Radar asks then.
     */
    public static List<String> atFirst(Context c) {
        return atFirst(Build.VERSION.SDK_INT, MakerApp.find(c) != null);
    }

    static List<String> atFirst(int sdk, boolean makerApp) {
        List<String> out = new ArrayList<>();
        out.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        out.add(Manifest.permission.ACCESS_FINE_LOCATION);
        if (makerApp && sdk < 33) out.add(FILES);
        return out;
    }

    /** The files of the recorder may not be read yet. */
    public static boolean files(Context c) {
        return Build.VERSION.SDK_INT < 33 && !granted(c, FILES);
    }

    /** Main process of Radar only: a confirmed view of the recorder. */
    public static boolean recorder(RadarSettings s) {
        for (SourceConfig x : s.confirmed()) if (x.isRecorder()) return true;
        return false;
    }

    public static boolean cameras(RadarSettings s) {
        for (SourceConfig x : s.confirmed()) if (x.isCamera()) return true;
        return false;
    }

    private static boolean granted(Context c, String permission) {
        return c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }
}
