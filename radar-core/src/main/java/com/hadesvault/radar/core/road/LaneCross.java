/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.road;

import com.hadesvault.radar.core.car.Attention;
import com.hadesvault.radar.core.source.Place;

/**
 * Whether the car runs over a line of its lane. One line is enough, but the car must have been well away from it for a while.
 * With the turn signal to that side, and shortly after it, the driver wants it. Lengths as in {@link GroundView}.
 */
final class LaneCross {
    /** From the middle of the car: well inside of the lane, and the wheel at the line. The car is about 2.6 wide. */
    static final float INSIDE = 1.9f, AT_LINE = 1.25f;
    static final long INSIDE_MS = 2000, HOLD_MS = 200;
    /** Without seeing the line so long everything starts again. */
    private static final long LOST_MS = 1000;
    /** A line that is suddenly so much nearer is another one. */
    private static final float JUMP = 1.2f;
    /** The lever springs back before the change of the lane is over. */
    static final long WANTED_MS = 5000;

    private static final class Side {
        final Place place;
        long seenMs = -1, insideMs = -1, edgeMs = -1, signalMs = -1;
        float away;
        boolean ready;

        Side(Place place) {
            this.place = place;
        }

        void restart() {
            seenMs = insideMs = edgeMs = -1;
            ready = false;
        }

        /** @return true when the car runs over it now */
        boolean look(LaneWatch.Line line, long now) {
            if (line == null || line.lastMs != now) return false;
            float at = Math.abs(line.at(LaneWatch.COMPARE));
            if (seenMs < 0 || now - seenMs > LOST_MS || Math.abs(at - away) > JUMP) restart();
            seenMs = now;
            away = at;
            if (at < INSIDE) insideMs = -1;
            else if (insideMs < 0) insideMs = now;
            if (at > AT_LINE) edgeMs = -1;
            else if (edgeMs < 0) edgeMs = now;
            ready |= insideMs >= 0 && now - insideMs >= INSIDE_MS;
            return ready && edgeMs >= 0 && now - edgeMs >= HOLD_MS;
        }
    }

    private final Side left = new Side(Place.LEFT), right = new Side(Place.RIGHT);

    /** @return the side to which the car leaves its lane without a signal, once for each time; mostly null */
    Place look(LaneWatch lanes, Attention signal, long now) {
        boolean overLeft = left.look(lanes.left, now);
        boolean overRight = right.look(lanes.right, now);
        if (signal.urgent(left.place)) left.signalMs = now;
        if (signal.urgent(right.place)) right.signalMs = now;
        if (!overLeft && !overRight) return null;
        Side over = overLeft ? left : right;
        // Now it is in another lane, where the same line is on the other side.
        left.restart();
        right.restart();
        return over.signalMs >= 0 && now - over.signalMs <= WANTED_MS ? null : over.place;
    }
}
