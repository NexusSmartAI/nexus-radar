/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import android.content.ComponentCallbacks2;
import android.content.res.Configuration;
import android.os.SystemClock;

/**
 * What Radar does when Android says that memory gets short: what can be made again is thrown away, and for a minute the pictures
 * for the screen are made with half of their sides. The detection goes on as it is. Each owner of such memory looks here on its
 * own thread, so nothing is taken away from a thread that uses it. Any thread.
 */
public final class MemoryCare {
    static final long TIGHT_MS = 60_000;
    private static final MemoryCare ONE = new MemoryCare();

    private volatile int round;
    private volatile long tightUntil;

    /** Hears Android's word for the whole process. */
    static final class Ear implements ComponentCallbacks2 {
        @Override
        public void onTrimMemory(int level) {
            if (ONE.trim(level, SystemClock.elapsedRealtime())) Stats.get().event("memory_short_" + level);
        }

        @Override
        public void onLowMemory() {
            onTrimMemory(TRIM_MEMORY_COMPLETE);
        }

        @Override
        public void onConfigurationChanged(Configuration c) {
        }
    }

    /** Grows each time when caches should go. An owner compares it with the number that it has seen last. */
    public static int round() {
        return ONE.round;
    }

    /** By how much the sides of a picture for the screen are divided now: 1, or 2 while memory is short. */
    public static int part() {
        return ONE.part(SystemClock.elapsedRealtime());
    }

    int rounds() {
        return round;
    }

    int part(long now) {
        return now < tightUntil ? 2 : 1;
    }

    /** @param level see ComponentCallbacks2. That only our pages were hidden is no lack of memory. @return whether it counts */
    synchronized boolean trim(int level, long now) {
        if (level < ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW || level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) return false;
        round++;
        if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL || level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE) {
            tightUntil = now + TIGHT_MS;
        }
        return true;
    }
}
