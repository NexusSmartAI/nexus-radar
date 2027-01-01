/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.os.Parcel;
import android.os.SystemClock;
import android.view.Surface;

/** The canvas of a surface that another process shows: drawn by the graphics chip where that works, else by the processor. One thread. */
final class PanelCanvas {
    /** One for all surfaces of this process. */
    private static ChipTrial chip;

    private final ChipTrial trial;
    private Surface surface;
    /** The same surface once more. What the chip has used the processor can use only after the chip has let go of it. */
    private Surface spare;
    private boolean byChip;
    private long sinceMs;

    /** @param own it is the surface of the own launcher; of others nobody knows what they do with it */
    PanelCanvas(Context c, Surface surface, boolean own) {
        this.surface = surface;
        trial = own ? trial(c) : null;
    }

    private static synchronized ChipTrial trial(Context c) {
        if (chip != null) return chip;
        // Another version may draw in another way, so it begins anew.
        String key = "trials-" + installed(c);
        SharedPreferences kept = c.getApplicationContext().getSharedPreferences("chip", Context.MODE_PRIVATE);
        return chip = new ChipTrial(new ChipTrial.Store() {
            @Override
            public int trials() {
                return kept.getInt(key, 0);
            }

            @SuppressWarnings("ApplySharedPref")
            @Override
            public void trials(int n) {
                kept.edit().putInt(key, n).commit();
            }
        });
    }

    private static long installed(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).lastUpdateTime;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return 0;
        }
    }

    boolean valid() {
        return surface.isValid();
    }

    /** See {@link com.hadesvault.radar.car.Pace#next}. The chip works beside the processor, so its pictures cost the detector less. */
    int share() {
        return byChip ? 2 : 4;
    }

    /** Throws when the surface is gone. */
    Canvas lock() {
        byChip = trial != null && trial.use(SystemClock.elapsedRealtime());
        if (byChip) {
            try {
                if (spare == null) spare = copy(surface);
                Canvas c = surface.lockHardwareCanvas();
                sinceMs = SystemClock.elapsedRealtime();
                return c;
            } catch (RuntimeException e) {
                byProcessor();
            }
        } else if (spare != null) {
            byProcessor();
        }
        Canvas c = surface.lockCanvas(null);
        sinceMs = SystemClock.elapsedRealtime();
        return c;
    }

    /** @return how long this picture took, in ms */
    long post(Canvas c) {
        try {
            surface.unlockCanvasAndPost(c);
        } catch (RuntimeException e) {
            if (!byChip || !surface.isValid()) throw e;
            byProcessor();
        }
        long now = SystemClock.elapsedRealtime();
        if (byChip) trial.drew(now - sinceMs, now);
        return now - sinceMs;
    }

    private void byProcessor() {
        // A surface that has gone in the meantime says nothing about the chip.
        if (surface.isValid()) trial.failed();
        byChip = false;
        if (spare == null) return;
        surface.release();
        surface = spare;
        spare = null;
    }

    private static Surface copy(Surface s) {
        Parcel p = Parcel.obtain();
        try {
            s.writeToParcel(p, 0);
            p.setDataPosition(0);
            return Surface.CREATOR.createFromParcel(p);
        } finally {
            p.recycle();
        }
    }

    void release() {
        surface.release();
        if (spare != null) spare.release();
        if (trial != null) trial.ended();
    }
}
