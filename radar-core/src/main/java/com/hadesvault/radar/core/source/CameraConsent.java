/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import android.content.Context;
import android.os.Build;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * The owner has said, after a plain warning, that this player has no 360 picture and that its cameras may be used. It is a
 * small file and no setting, because a launcher reads it from its own process too. It counts only for the system on which it
 * was said: after an update of the player it is asked again. Any thread.
 */
public final class CameraConsent {
    private static final String NAME = "radar_cameras_chosen";
    /** Counts up when the warning says something new that must be read. */
    private static final String WARNING = "1 ";

    private CameraConsent() {
    }

    static boolean given(Context c) {
        return holds(file(c), mark());
    }

    /** Only after the warning, and only by a tap that says so. @return false when it could not be saved */
    public static boolean give(Context c) {
        return write(file(c), mark());
    }

    public static void takeBack(Context c) {
        // Without the file nothing is allowed; what cannot be deleted is made empty.
        File f = file(c);
        if (!f.delete() && f.exists()) write(f, "");
    }

    static boolean holds(File f, String mark) {
        try {
            return f.isFile() && mark.equals(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            return false; // In doubt no camera is opened.
        }
    }

    static boolean write(File f, String mark) {
        try {
            Files.write(f.toPath(), mark.getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static File file(Context c) {
        return new File(c.getFilesDir(), NAME);
    }

    private static String mark() {
        return WARNING + Build.FINGERPRINT;
    }
}
