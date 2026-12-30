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
import com.hadesvault.radar.core.recorder.FolderAccess;
import com.hadesvault.radar.core.recorder.VideoAccess;
import com.hadesvault.radar.core.source.CameraGuard;
import com.hadesvault.radar.core.source.MakerApp;
import com.hadesvault.radar.core.source.SourceConfig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Which permissions Radar needs on this player. For its own pages, and for a launcher that asks for everything in one go.
 * It reads the settings, so not in a tight loop. Any thread.
 */
public final class RadarNeeds {
    /** The permission that decides about the video of the recorder on this Android. Ask for {@link #fileQuestion} instead. */
    public static final String FILES = VideoAccess.needed(Build.VERSION.SDK_INT);

    private RadarNeeds() {
    }

    /** Radar looks at the video of the player's recorder here, and opens no camera. */
    public static boolean readsRecorder(Context c) {
        // Also in a process of a launcher that never reads the settings of Radar.
        if (MakerApp.find(c) != null) return true;
        RadarSettings s = SettingsStore.read(c);
        return recorder(s) && !cameras(c, s);
    }

    /**
     * The permissions of Android that are still missing, for one question: the pictures, then the speed. Empty when nothing is
     * missing. Without the speed Radar works, but most warnings wait for it.
     */
    public static String[] missing(Context c) {
        RadarSettings s = SettingsStore.read(c);
        boolean recorder = MakerApp.find(c) != null || recorder(s);
        List<String> out = chosen(Build.VERSION.SDK_INT, recorder && files(c), cameras(c, s));
        out.removeIf(p -> granted(c, p));
        return out.toArray(new String[0]);
    }

    /**
     * Each permission only when the owner has chosen something that needs it. Views of the recorder and a camera of its own can be
     * set up side by side; then both are needed. The files are the last ones, see LivePage.
     */
    static List<String> chosen(int sdk, boolean files, boolean cameras) {
        List<String> out = new ArrayList<>();
        out.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        out.add(Manifest.permission.ACCESS_FINE_LOCATION);
        if (cameras) out.add(Manifest.permission.CAMERA);
        if (files) out.addAll(Arrays.asList(VideoAccess.question(sdk)));
        return out;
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
        if (makerApp) out.addAll(Arrays.asList(VideoAccess.question(sdk)));
        return out;
    }

    /** The files of the recorder may not be read yet: not all videos are allowed, and no folder is chosen. */
    public static boolean files(Context c) {
        return VideoAccess.of(c) != VideoAccess.ALL && !FolderAccess.chosen(c);
    }

    /** Android 14 and newer: the user has allowed only videos that he has picked, and the newest one is never among them. */
    public static boolean onlySomeFiles(Context c) {
        return VideoAccess.of(c) == VideoAccess.SOME && !FolderAccess.chosen(c);
    }

    /** What to ask Android for to read the video of the recorder; {@link #FILES} is the last one. */
    public static String[] fileQuestion() {
        return VideoAccess.question(Build.VERSION.SDK_INT);
    }

    /** Main process of Radar only: a confirmed view of the recorder. */
    public static boolean recorder(RadarSettings s) {
        for (SourceConfig x : s.confirmed()) if (x.isRecorder()) return true;
        return false;
    }

    /** A camera is confirmed, and Radar may open cameras on this player, see CameraRule. */
    public static boolean cameras(Context c, RadarSettings s) {
        return camera(s) && !CameraGuard.forbidden(c);
    }

    /** A camera is confirmed. It says nothing about whether it may be opened, so it is only the first half of the answer. */
    private static boolean camera(RadarSettings s) {
        for (SourceConfig x : s.confirmed()) if (x.isCamera()) return true;
        return false;
    }

    private static boolean granted(Context c, String permission) {
        return c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }
}
