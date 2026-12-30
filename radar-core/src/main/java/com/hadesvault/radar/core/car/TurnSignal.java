/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.car;

import java.util.Locale;
import java.util.function.UnaryOperator;

/**
 * Whether the turn signal is on, as far as the player tells it. It only reads one system property. On the player that is known
 * its value is the same for both sides, so nobody here may ever say left or right. One thread. No Android classes.
 */
public final class TurnSignal {
    /** "0" at rest. Seen on one kind of player; the values of others are not known. */
    public static final String PROPERTY = "sys.xy.backcar.lrstatus";
    /** The value may go off and on with the lamp. */
    static final long HOLD_MS = 1500;
    /** Nobody signals for so long before a corner. Then the value means something else. */
    static final long STUCK_MS = 180_000;

    private final UnaryOperator<String> props;
    /** It was seen at rest, so the player really has this signal. */
    private boolean rested;
    private boolean lit;
    private long began;
    private long seen;
    private boolean on;

    /** @param props reads a property, see {@link PlayerProps#get} */
    public TurnSignal(UnaryOperator<String> props) {
        this.props = props;
    }

    /** About four times a second, only while somebody needs it. @return it is on */
    public boolean look(long now) {
        String v = props.apply(PROPERTY);
        if (rest(v)) {
            rested |= v != null && !v.isEmpty();
            if (now - seen > HOLD_MS) lit = false;
        } else if (rested) {
            if (!lit) began = now;
            lit = true;
            seen = now;
        }
        on = lit && now - began <= STUCK_MS;
        return on;
    }

    /** What the last look has found. */
    public boolean on() {
        return on;
    }

    /** Radar ends. */
    public void stop() {
        lit = rested = on = false;
    }

    private static boolean rest(String v) {
        if (v == null) return true;
        switch (v.toLowerCase(Locale.ROOT)) {
            case "":
            case "0":
            case "none":
            case "stop":
            case "off":
            case "false":
                return true;
            default:
                return false;
        }
    }
}
