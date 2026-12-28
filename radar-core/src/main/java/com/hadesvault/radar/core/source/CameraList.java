/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

import com.hadesvault.radar.core.Base;

import android.content.Context;
import android.graphics.ImageFormat;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.util.Range;
import android.util.Size;

import java.util.ArrayList;
import java.util.List;

/** The cameras that Android really gives to normal apps. Slow calls: use it in the background. */
public final class CameraList {
    private CameraList() {
    }

    public static List<CameraInfo> read(Context c) throws CameraAccessException {
        List<CameraInfo> out = new ArrayList<>();
        CameraManager manager = c.getSystemService(CameraManager.class);
        if (manager == null) return out;
        for (String id : manager.getCameraIdList()) {
            try {
                CameraInfo info = info(id, manager.getCameraCharacteristics(id));
                if (info != null) out.add(info);
            } catch (CameraAccessException | RuntimeException e) {
                // One broken entry must not hide the other cameras.
                Base.of(c).report("camera_details", e);
            }
        }
        return out;
    }

    /** @return null for a device that gives no normal picture, for example a depth sensor */
    private static CameraInfo info(String id, CameraCharacteristics c) {
        StreamConfigurationMap map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        if (map == null) return null;
        int[] preview = sizes(map.getOutputSizes(SurfaceTexture.class));
        int[] frames = sizes(map.getOutputSizes(ImageFormat.YUV_420_888));
        if (preview.length == 0 || frames.length == 0) return null;
        Integer facing = c.get(CameraCharacteristics.LENS_FACING);
        Integer angle = c.get(CameraCharacteristics.SENSOR_ORIENTATION);
        CameraInfo.Side side = facing == null || facing == CameraMetadata.LENS_FACING_EXTERNAL
                ? CameraInfo.Side.EXTERNAL
                : facing == CameraMetadata.LENS_FACING_FRONT ? CameraInfo.Side.FRONT : CameraInfo.Side.BACK;
        boolean focus = false;
        int[] modes = c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
        if (modes != null) {
            for (int m : modes) focus |= m == CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO;
        }
        int turn = angle == null ? 0 : Geometry.norm(angle) / 90 * 90;
        return new CameraInfo(id, side, turn, focus, preview, frames,
                rates(c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)));
    }

    private static int[] rates(Range<Integer>[] all) {
        if (all == null) return new int[0];
        int[] out = new int[all.length * 2];
        for (int i = 0; i < all.length; i++) {
            out[i * 2] = all[i].getLower();
            out[i * 2 + 1] = all[i].getUpper();
        }
        return out;
    }

    private static int[] sizes(Size[] all) {
        if (all == null) return new int[0];
        int[] out = new int[all.length * 2];
        for (int i = 0; i < all.length; i++) {
            out[i * 2] = all[i].getWidth();
            out[i * 2 + 1] = all[i].getHeight();
        }
        return out;
    }
}
