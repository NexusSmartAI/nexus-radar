/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

/**
 * Whether the graphics chip draws the panel. That is faster, but some players have a faulty driver that throws, draws slowly or ends
 * the whole process. So each start of a process is a trial until some pictures went well: when two trials in a row have no end, or
 * one fails, the processor draws from then on. No Android classes.
 */
final class ChipTrial {
    /** Kept over the end of the process. */
    interface Store {
        int trials();

        /** Written before this returns. */
        void trials(int n);
    }

    /** So many trials without an end mean that the chip must not be used. */
    static final int MOST = 2;
    /** It went well after so many pictures and so long. */
    private static final int PICTURES = 10;
    private static final long WELL_MS = 3000;
    /** The mean of one picture, over so many of them, must not be longer. */
    private static final long SLOW_MS = 60;
    private static final int MEAN_OF = 40;

    private final Store store;
    private boolean begun, well, off;
    private int before;
    private long sinceMs;
    private int pictures;
    private int counted;
    private long sum;

    ChipTrial(Store store) {
        this.store = store;
    }

    /** Before a picture. */
    synchronized boolean use(long now) {
        if (begun || off) return !off;
        before = store.trials();
        off = before >= MOST;
        if (off) return false;
        store.trials(before + 1);
        begun = true;
        sinceMs = now;
        pictures = 0;
        return true;
    }

    /** One more was drawn by the chip. @param ms that it took */
    synchronized void drew(long ms, long now) {
        if (off) return;
        pictures++;
        if (!well && pictures >= PICTURES && now - sinceMs >= WELL_MS) {
            well = true;
            store.trials(0);
        }
        sum += ms;
        if (++counted < MEAN_OF) return;
        if (sum > SLOW_MS * counted) failed();
        counted = 0;
        sum = 0;
    }

    /** From now on the processor draws, also after the next start. */
    synchronized void failed() {
        off = true;
        store.trials(MOST);
    }

    /** The panel is closed as usual, so a trial without an end says nothing. */
    synchronized void ended() {
        if (!begun || well || off) return;
        begun = false;
        store.trials(before);
    }
}
