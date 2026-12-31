/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core;

import com.hadesvault.radar.core.recorder.CopyMark;

import android.content.Context;
import android.os.Debug;
import android.os.Process;
import android.os.SystemClock;

import java.io.File;
import java.io.IOException;

/** Writes the numbers of {@link Stats} once a minute while Radar runs. Main thread; the disk work is done in the background. */
final class StatsWriter {
    private static final long EACH_MS = 60_000;
    /** The rest of a run that is shorter says nothing. */
    private static final long LEAST_MS = 10_000;

    private final Base base;
    private final StatsFile file;
    private final File folder;
    private long lastMs;

    StatsWriter(Context c) {
        base = Base.of(c);
        folder = new File(c.getFilesDir(), "radar");
        file = new StatsFile(folder, StatsFile.MAX_BYTES);
    }

    void begin() {
        lastMs = SystemClock.elapsedRealtime();
        // After the last line of the run before, which may still be written.
        base.io(() -> Stats.get().begin(SystemClock.elapsedRealtime(), Process.getElapsedCpuTime()));
    }

    /** @param hidden see {@link Stats#hidden} */
    void tick(long hidden) {
        if (SystemClock.elapsedRealtime() - lastMs >= EACH_MS) write(hidden);
    }

    void end(long hidden) {
        if (SystemClock.elapsedRealtime() - lastMs >= LEAST_MS) write(hidden);
    }

    private void write(long hidden) {
        lastMs = SystemClock.elapsedRealtime();
        base.io(() -> {
            Stats.Usage u = new Stats.Usage();
            u.cpuMs = Process.getElapsedCpuTime();
            Runtime r = Runtime.getRuntime();
            u.javaKb = (r.totalMemory() - r.freeMemory()) / 1024;
            u.nativeKb = Debug.getNativeHeapAllocatedSize() / 1024;
            String[] threads = new File("/proc/self/task").list();
            u.threads = threads == null ? Thread.activeCount() : threads.length;
            u.processS = (SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()) / 1000;
            Stats.get().hidden(hidden);
            if (CopyMark.fresh(folder, System.currentTimeMillis())) Stats.get().recorder.copied();
            try {
                file.add(Stats.get().line(System.currentTimeMillis(), SystemClock.elapsedRealtime(), u));
            } catch (IOException e) {
                base.report("stats", e);
            }
        });
    }
}
