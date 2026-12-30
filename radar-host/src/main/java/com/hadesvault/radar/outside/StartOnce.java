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

    private StartOnce() {
    }

    /**
     * @param boot number of starts of the player
     * @param used the one in which Radar has run or was asked for
     * @param nap  how long the player has slept since then, in ms
     * @param told Android itself has just told that the player has started
     */
    static boolean allowed(long boot, long used, long nap, boolean told) {
        if (nap >= SLEEP_MS) return true;
        return boot == UNKNOWN ? told : boot != used;
    }

    /** @param ends how often it has come back already @param passed since the first of them */
    static boolean again(int ends, long passed) {
        return ends < MOST_ENDS || passed < 0 || passed > ENDS_MS;
    }

    /** Uses the one start up, whether something comes of it or not. @return whether it was still there */
    static synchronized boolean take(Context c, boolean told) {
        long boot = boot(c);
        long slept = SystemClock.elapsedRealtime() - SystemClock.uptimeMillis();
        SharedPreferences p = prefs(c);
        long used = p.getLong(BOOT, UNKNOWN);
        long nap = boot == used ? slept - p.getLong(SLEPT, 0) : 0;
        p.edit().putLong(BOOT, boot).putLong(SLEPT, slept).apply();
        return allowed(boot, used, nap, told);
    }

    /**
     * Radar has begun to run.
     *
     * @param tapped by the user, so all that was before is forgotten
     */
    static synchronized void began(Context c, boolean tapped) {
        SharedPreferences p = prefs(c);
        long now = SystemClock.elapsedRealtime();
        long passed = now - p.getLong(ENDS_SINCE, 0);
        int ends = tapped || passed < 0 || passed > ENDS_MS ? 0 : p.getInt(ENDS, 0);
        SharedPreferences.Editor e = p.edit();
        if (ends == 0) e.putLong(ENDS_SINCE, now);
        if (!tapped && p.getBoolean(RUNS, false)) ends++;
        e.putBoolean(RUNS, true).putInt(ENDS, ends).apply();
    }

    /** Radar was stopped, by the user or because it cannot go on. */
    static synchronized void ended(Context c) {
        prefs(c).edit().putBoolean(RUNS, false).apply();
    }

    /** Radar does not run although nobody has stopped it: its process was ended. */
    static synchronized boolean wasEnded(Context c) {
        return prefs(c).getBoolean(RUNS, false);
    }

    /** The same, and it has not come back too often. */
    static synchronized boolean mayComeBack(Context c) {
        SharedPreferences p = prefs(c);
        return wasEnded(c)
                && again(p.getInt(ENDS, 0), SystemClock.elapsedRealtime() - p.getLong(ENDS_SINCE, 0));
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
