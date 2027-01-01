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
    /** It went well after so many pictures and so long. Few, because on a still road there is only one in two seconds. */
    private static final int PICTURES = 3;
    private static final long WELL_MS = 3000;
    /** Not more than half of so many pictures may take longer. Counted, so that one long stall of the player is no reason. */
    private static final long SLOW_MS = 60;
    private static final int OF = 40;

    private final Store store;
    private boolean begun, well, off;
    private int before;
    private long sinceMs;
    private int pictures;
    private int counted;
    private int slow;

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
        if (ms > SLOW_MS) slow++;
        if (++counted < OF) return;
        if (2 * slow > OF) failed();
        counted = 0;
        slow = 0;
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
