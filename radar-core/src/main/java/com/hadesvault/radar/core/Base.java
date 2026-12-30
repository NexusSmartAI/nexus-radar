/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** One background thread for short work, which ends when it has nothing to do, and the fault file. Any thread. */
public final class Base {
    private static Base one;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor io = new ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>());
    private final FaultFile faults;

    private Base(Context app) {
        io.allowCoreThreadTimeOut(true);
        faults = new FaultFile(new File(app.getFilesDir(), "radar_faults.txt"));
    }

    public static synchronized Base of(Context c) {
        if (one == null) one = new Base(c.getApplicationContext());
        return one;
    }

    /** Only for a process that belongs to Radar alone. A launcher keeps the faults of its home screen itself. */
    public void catchCrashes() {
        Thread.UncaughtExceptionHandler next = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, t) -> {
            try {
                faults.add("crash", t, true);
            } finally {
                if (next != null) next.uncaughtException(thread, t);
            }
        });
    }

    public FaultFile faults() {
        return faults;
    }

    public void io(Runnable work) {
        io.execute(work);
    }

    public void main(Runnable work) {
        main.post(work);
    }

    /** Remembers a fault that was handled. @param tag fixed words only, never private data */
    public void report(String tag, Throwable t) {
        io(() -> faults.add("handled: " + tag, t, false));
    }
}
