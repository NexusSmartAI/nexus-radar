/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.util.concurrent.TimeUnit;

/**
 * Radar reads one or more videos, the set-up reads one alone: never both at the same time, because a second decoder can be
 * too much for a player. A thread that hangs in the player's own code never leaves, so nobody waits for ever. Any thread.
 */
final class ReaderTurn {
    private int radar;
    private int alone;

    /** Waits until the others have left, but not longer than so. @param setUp nobody else may read */
    synchronized void enter(boolean setUp, long mostMs) {
        long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(mostMs);
        while ((setUp ? radar + alone : alone) > 0) {
            long left = TimeUnit.NANOSECONDS.toMillis(end - System.nanoTime());
            if (left <= 0) break;
            try {
                wait(left);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (setUp) alone++;
        else radar++;
    }

    synchronized void leave(boolean setUp) {
        if (setUp) alone--;
        else radar--;
        notifyAll();
    }
}
