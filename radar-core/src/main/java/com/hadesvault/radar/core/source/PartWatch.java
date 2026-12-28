/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.source;

/**
 * Looks at small samples of a screen part. Protected windows are black in the capture. A part that does not change by a
 * single step for some seconds is no camera picture: a real one always has some noise. One thread only.
 */
final class PartWatch {
    enum State {
        LIVE,
        /** Protected against capture, or nothing is shown there. */
        BLACK,
        /** Frozen, or something else than a camera picture is shown. */
        STILL,
        /** Not from {@link #look}: the fixed place says that the 360 picture is not shown, see {@link AnchorWatch}. */
        AWAY
    }

    static final int W = 96, H = 54;
    static final long BLACK_MS = 1500;
    static final long STILL_MS = 3000;
    /** Protected windows are exactly black; a dark camera picture still has noise and drawings. */
    private static final int BLACK = 3;

    private final byte[] before = new byte[W * H];
    private boolean seen;
    private boolean black;
    private long blackMs;
    private long changedMs;

    /** @param grey W * H values */
    State look(byte[] grey, long now) {
        boolean dark = true;
        boolean same = seen;
        for (int i = 0; i < before.length; i++) {
            dark &= (grey[i] & 0xFF) <= BLACK;
            same &= grey[i] == before[i];
            before[i] = grey[i];
        }
        seen = true;
        if (!same) changedMs = now;
        if (dark && !black) blackMs = now;
        black = dark;
        if (dark) return now - blackMs >= BLACK_MS ? State.BLACK : State.LIVE;
        return now - changedMs >= STILL_MS ? State.STILL : State.LIVE;
    }

    void restart() {
        seen = false;
        black = false;
    }
}
