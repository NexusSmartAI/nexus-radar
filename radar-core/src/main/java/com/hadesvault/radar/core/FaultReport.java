/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import android.content.Context;
import android.hardware.camera2.CameraAccessException;
import android.os.Build;

import com.hadesvault.radar.core.detect.DetectorRuntime;
import com.hadesvault.radar.core.detect.ModelFile;
import com.hadesvault.radar.core.source.CameraInfo;
import com.hadesvault.radar.core.source.CameraList;
import com.hadesvault.radar.core.source.SizePicker;

/** Text of the export file. Holds no picture and nothing about what the cameras saw. */
public final class FaultReport {
    private FaultReport() {
    }

    /** Background only. */
    public static String build(Context c, String version) {
        StringBuilder b = new StringBuilder(2048);
        b.append("NexusRadar ").append(version).append('\n');
        b.append("Android ").append(Build.VERSION.RELEASE).append(", API ").append(Build.VERSION.SDK_INT).append('\n');
        b.append("Device ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        DetectorRuntime runtime = DetectorRuntime.installed();
        ModelFile model = ModelFile.inspect(c.getAssets()::open, runtime == null ? null : runtime.name());
        b.append("Detection ").append(model.status).append('\n');
        try {
            for (CameraInfo i : CameraList.read(c)) {
                b.append("Camera ").append(i.side).append(", turn ").append(i.sensorTurn);
                int p = SizePicker.preview(i.previewSizes);
                b.append(", preview ").append(i.previewSizes[p]).append('x').append(i.previewSizes[p + 1]);
                b.append(", ").append(i.frameSizes.length / 2).append(" picture sizes\n");
            }
        } catch (CameraAccessException | RuntimeException e) {
            b.append("Camera list failed: ").append(e.getClass().getName()).append('\n');
        }
        String faults = Base.of(c).faults().text();
        return b.append('\n').append(faults.isEmpty() ? "No faults recorded.\n" : faults).toString();
    }
}
