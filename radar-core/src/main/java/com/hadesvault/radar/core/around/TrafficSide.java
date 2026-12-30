/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.around;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * On which side of the road the country drives, when an app around Radar has found out in which country the car is. It is a
 * small file and no setting, because a launcher writes it in its own process. Without it the side is not known. Any thread.
 */
public final class TrafficSide {
    private static final String NAME = "radar_traffic_side";

    private TrafficSide() {
    }

    /** From the app around Radar, as soon as it knows, and again after a change. Writes only what is new. */
    public static void tell(Context c, Traffic side) {
        write(new File(c.getFilesDir(), NAME), side);
    }

    public static Traffic told(Context c) {
        return read(new File(c.getFilesDir(), NAME));
    }

    static void write(File f, Traffic side) {
        if (read(f) == side) return;
        try {
            Files.write(f.toPath(), side.name().getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            // Then it stays unknown, or what it was. It is told again at the next start.
        }
    }

    static Traffic read(File f) {
        try {
            // Anything else in the file is nothing that we know.
            if (f.isFile() && f.length() < 20) return Traffic.valueOf(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            // Not there, or in the middle of being written.
        }
        return Traffic.UNKNOWN;
    }
}
