/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * Allows one start without a tap in each start of the car, for a Radar that is built into a launcher. There both Android's
 * message about the start and the card on the home screen ask for it, in any order. Many players only sleep while the car is
 * parked, so a sleep of a minute counts as a start too. A Radar that the user has stopped must stay stopped until then, also
 * after Android has ended the launcher and started it again. But a Radar that was running when its process was ended comes
 * back, for example after a USB stick was pulled out or after an update of the app; not for ever, if it ends again and
 * again. Any thread.
 */
final class StartOnce {
    /** Android does not say how often the player was started. */
    static final long UNKNOWN = -1;
    static final long SLEEP_MS = 60_000;
    /** So often it comes back within this time. After that only the next start of the car or a tap helps, or some waiting. */
    static final int MOST_ENDS = 5;
    static final long ENDS_MS = 10 * 60_000;
    private static final String BOOT = "boot", SLEPT = "slept", RUNS = "runs", ENDS = "ends", ENDS_SINCE = "ends_since";

    /** What is kept from one process to the next. No Android classes. */
    static final class Memory {
        /** The start of the player in which Radar has run or was asked for. */
        long boot = UNKNOWN;
        /** How long the player had slept then, since it was switched on. */
        long slept;
        /** Radar runs, or its process was ended while it did. */
        boolean runs;
        /** So often it has come back, and since when. */
        int ends;
        long endsSince;

        /**
         * Uses the one start up, whether something comes of it or not.
         *
         * @param told Android itself has just told that the player has started
         * @return whether it was still there
         */
        boolean take(long boot, long slept, boolean told) {
            long nap = boot == this.boot ? slept - this.slept : 0;
            boolean fresh = nap >= SLEEP_MS || (boot == UNKNOWN ? told : boot != this.boot);
            this.boot = boot;
            this.slept = slept;
            // What went wrong in the last drive says nothing about this one, and the clock of the player may begin at 0 again.
            if (fresh) ends = 0;
            return fresh;
        }

        /** Radar has begun to run. @param back by itself, after its process was ended; else all that was before is forgotten */
        void began(long now, boolean back) {
            long passed = now - endsSince;
            if (!back || passed < 0 || passed > ENDS_MS) ends = 0;
            if (ends == 0) endsSince = now;
            if (back) ends++;
            runs = true;
        }

        boolean mayComeBack(long now) {
            long passed = now - endsSince;
            return runs && (ends < MOST_ENDS || passed < 0 || passed > ENDS_MS);
        }
    }

    private StartOnce() {
    }

    /** See {@link Memory#take}. */
    static synchronized boolean take(Context c, boolean told) {
        Memory m = read(c);
        boolean fresh = m.take(boot(c), SystemClock.elapsedRealtime() - SystemClock.uptimeMillis(), told);
        write(c, m);
        return fresh;
    }

    static synchronized void began(Context c, boolean back) {
        Memory m = read(c);
        m.began(SystemClock.elapsedRealtime(), back);
        write(c, m);
    }

    /** Radar was stopped, by the user or because it cannot go on. */
    static synchronized void ended(Context c) {
        prefs(c).edit().putBoolean(RUNS, false).apply();
    }

    /** Radar does not run although nobody has stopped it: its process was ended. */
    static synchronized boolean wasEnded(Context c) {
        return read(c).runs;
    }

    /** The same, and it has not come back too often. */
    static synchronized boolean mayComeBack(Context c) {
        return read(c).mayComeBack(SystemClock.elapsedRealtime());
    }

    private static Memory read(Context c) {
        SharedPreferences p = prefs(c);
        Memory m = new Memory();
        m.boot = p.getLong(BOOT, UNKNOWN);
        m.slept = p.getLong(SLEPT, 0);
        m.runs = p.getBoolean(RUNS, false);
        m.ends = p.getInt(ENDS, 0);
        m.endsSince = p.getLong(ENDS_SINCE, 0);
        return m;
    }

    private static void write(Context c, Memory m) {
        prefs(c).edit().putLong(BOOT, m.boot).putLong(SLEPT, m.slept).putBoolean(RUNS, m.runs)
                .putInt(ENDS, m.ends).putLong(ENDS_SINCE, m.endsSince).apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("start", Context.MODE_PRIVATE);
    }

    private static long boot(Context c) {
        try {
            return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, (int) UNKNOWN);
        } catch (RuntimeException e) {
            return UNKNOWN;
        }
    }
}
