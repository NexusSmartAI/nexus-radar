/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

/**
 * How old a picture is. The video says when its pictures were taken, but on a clock of its own. The fastest way of a picture
 * from the camera to this app fixes the two clocks to each other, so the age is a lower bound: the time that even the fastest
 * picture needed cannot be seen from here. The name of the file gives an upper bound for that hidden part. One thread.
 */
final class VideoClock {
    static final long UNKNOWN = -1;
    /** More than this only says that the clock of the player was set in the meantime. */
    private static final long BELIEVED_MS = 10_000;
    private static final long NONE = Long.MAX_VALUE;

    private long offset = NONE;
    private long startWall = UNKNOWN;
    private long hidden = NONE;

    /** Another file: its time begins again. @param startWallMs from its name, or UNKNOWN */
    void restart(long startWallMs) {
        offset = NONE;
        startWall = startWallMs;
        hidden = NONE;
    }

    static long ms(long pts) {
        return pts / 90;
    }

    /** A whole picture has just come out of the file. */
    void arrived(long pts, long nowMs, long wallMs) {
        offset = Math.min(offset, nowMs - ms(pts));
        if (startWall != UNKNOWN) hidden = Math.min(hidden, Math.max(0, wallMs - startWall - ms(pts)));
    }

    /** When the picture was taken, on the clock of {@link #arrived}; it was not later. */
    long taken(long pts) {
        return offset == NONE ? 0 : ms(pts) + offset;
    }

    /** At most so much must be added to each age, or UNKNOWN. The name counts whole seconds, so this is rough. */
    long hiddenMs() {
        return hidden > BELIEVED_MS ? UNKNOWN : hidden;
    }
}
