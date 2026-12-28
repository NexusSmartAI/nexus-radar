/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import android.os.PowerManager;

/**
 * Asks Android for heat and free memory. Before Android 10 there is no public value for the heat; there only the measured
 * time per picture slows Radar down when the hot processor gets slower. Background thread only.
 */
final class StrainMeter {
    private final Strain.Watch watch = new Strain.Watch();
    private final PowerManager power;
    private final ActivityManager activity;
    private final ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();

    StrainMeter(Context c) {
        power = c.getSystemService(PowerManager.class);
        activity = c.getSystemService(ActivityManager.class);
    }

    Strain read(long now) {
        int heat = Build.VERSION.SDK_INT >= 29 && power != null ? power.getCurrentThermalStatus() : 0;
        if (activity == null) return watch.update(heat, false, Long.MAX_VALUE, 0, now);
        activity.getMemoryInfo(memory);
        return watch.update(heat, memory.lowMemory, memory.availMem, memory.threshold, now);
    }
}
