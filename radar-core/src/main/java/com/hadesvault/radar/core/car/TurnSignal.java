/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.car;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * The turn signal, as far as the player tells it. It only reads one system property; which of its values means which side it
 * learns by itself, see {@link TurnSides}. Until then the side is not known. One thread. No Android classes.
 */
public final class TurnSignal {
    /** "0" at rest. Seen on one kind of player; its other values are not known. */
    public static final String PROPERTY = "sys.xy.backcar.lrstatus";
    /** The value may go off and on with the lamp. */
    static final long HOLD_MS = 1500;
    /** Nobody signals for so long before a corner. Then the value means something else. */
    static final long STUCK_MS = 180_000;
    /** The lever often goes back shortly before the car has turned completely. */
    static final long AFTER_MS = 4000;
    /** A touch of the lever is no plan to turn. */
    static final long LEAST_MS = 1000;

    private final UnaryOperator<String> props;
    private final Consumer<String> memory;
    private final TurnSides sides;
    private final CornerWatch corner = new CornerWatch();
    /** It was seen at rest, so the player really has this signal. */
    private boolean rested;
    /** The value that is on, or was on until a moment ago. */
    private String value = "";
    private boolean on;
    private long began;
    private long seen;
    private long mixedUntil = Long.MIN_VALUE;
    /** This signal can still give a vote. */
    private boolean open;
    private Turn turn = Turn.NONE;

    /**
     * @param props  reads a property, see {@link PlayerProps#get}
     * @param known  what the memory got the last time, or ""
     * @param memory keeps the text when something was learned
     */
    public TurnSignal(UnaryOperator<String> props, String known, Consumer<String> memory) {
        this.props = props;
        this.memory = memory;
        sides = TurnSides.of(known);
    }

    /** About four times a second, only while somebody needs it. */
    public Turn look(long now) {
        String v = props.apply(PROPERTY);
        if (rest(v)) {
            rested |= v != null && !v.isEmpty();
            if (on && now - seen > HOLD_MS) on = false;
        } else if (rested) {
            if (!on || !v.equals(value)) {
                // Two values in turn are the hazard lights, or something that we do not understand.
                if (on) mixedUntil = now + HOLD_MS;
                value = v;
                began = now;
                open = true;
                corner.fresh();
            }
            on = true;
            seen = now;
        }
        turn = !on || now - began > STUCK_MS ? Turn.NONE : now < mixedUntil ? Turn.ON : sides.side(value);
        return turn;
    }

    /** What the last look has found. */
    public Turn turn() {
        return turn;
    }

    /**
     * Each answer of GPS, to learn the side.
     *
     * @param bearing   NaN when not known
     * @param kmh       NaN when not known
     * @param backwards the car drives backwards, so its course is the wrong way round
     */
    public void course(float bearing, float kmh, boolean backwards, long now) {
        if (backwards) {
            corner.clear();
            open = false;
            return;
        }
        int way = corner.course(bearing, kmh, now);
        if (!open || way == 0 || now < mixedUntil || now - began < LEAST_MS) return;
        if (on ? now - began > STUCK_MS : now - seen > AFTER_MS) {
            open = false;
            return;
        }
        open = false; // One vote for each signal.
        String before = sides.toString();
        sides.vote(value, way > 0);
        String after = sides.toString();
        if (!after.equals(before)) memory.accept(after);
    }

    /** Radar ends. What was learned stays. */
    public void stop() {
        on = false;
        open = false;
        rested = false;
        mixedUntil = Long.MIN_VALUE;
        turn = Turn.NONE;
        corner.clear();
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
