/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.io.File;

/**
 * The app around Radar copies to the stick of the recorder. It runs in another process, so it touches a file again and again
 * while it does. A single write to a busy stick can last for a minute, and nothing is touched then. An older file was left by a
 * process that has ended.
 */
public final class CopyMark {
    /** In the folder radar of the private storage. */
    private static final String NAME = "copy.on";
    static final long FRESH_MS = 90_000;

    private CopyMark() {
    }

    /** @param wall day and time now */
    public static boolean fresh(File folder, long wall) {
        long touched = new File(folder, NAME).lastModified();
        return touched != 0 && Math.abs(wall - touched) < FRESH_MS;
    }
}
