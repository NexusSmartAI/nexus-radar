/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.detect;

/**
 * The word for one followed thing, voted over all looks. It begins with the plain word for a vehicle, becomes exact when two
 * looks agree, and goes back after clearly more doubt than that, or as soon as its size speaks against it. So it does not jump
 * from car to lorry and back. All that rolls is one family: a look may take a two-wheeler for a car, and the next one not.
 */
final class Name {
    /** Votes for an exact name: so many are needed, and more than the most are not remembered. */
    private static final float NEEDED = 2, MOST = 4;
    /** An exact name ends below this. */
    private static final float LOST = 1;
    /** A plain look says less against an exact name: near things are often cut off by the edge of the picture. */
    private static final float PLAIN = 0.5f;
    /** A measured size that does not fit says much. */
    private static final float AGAINST = 1.5f;
    /** So many more looks must see another group. */
    private static final int OTHER = 2;
    /** So many looks in a row must see only a person before a two-wheeler that was never surely seen is forgotten: he only walked past it. */
    private static final int WALKS = 3;
    /** After looks that saw a two-wheeler, so many times more looks without one are needed before the careful limits end. */
    private static final float CYCLE_FADES = 1 / 3f;
    private static final float CYCLE_MOST = 2, CYCLE_LEAST = 0.3f;

    /** What to show. */
    private Kind shown;
    private Kind guess;
    private float votes;
    /** How much says that it can be a two-wheeler. */
    private float cycle;
    private int others;
    /** The two-wheeler was only seen weakly below a person. */
    private boolean weak;

    /** The first look. @param rider named after a two-wheeler that was only seen weakly */
    Kind begin(Kind k, boolean rider) {
        weak = rider;
        others = 0;
        // A two-wheeler has its name at once, and keeps it when the next look sees less.
        votes = k.plain() ? 0 : k.group == Kind.Group.CYCLE ? LOST + PLAIN : 1;
        guess = k.plain() ? null : k;
        cycle = twoWheeler(k) ? 1 : 0;
        // Only the exact names of vehicles are often wrong.
        return shown = k.group == Kind.Group.VEHICLE ? rolling() : k;
    }

    Kind begin(Kind k) {
        return begin(k, false);
    }

    Kind look(Kind k) {
        return look(k, false, false, false);
    }

    /**
     * One more look at the same thing.
     *
     * @param notCar its size rules out a car
     * @param notBig its size rules out a bus and a lorry
     * @param rider  as at {@link #begin(Kind, boolean)}
     * @return the word for it from now on
     */
    Kind look(Kind k, boolean notCar, boolean notBig, boolean rider) {
        // It has gone on; that nobody could say what it is at this look says nothing.
        if (k.group == Kind.Group.THING && k.plain() && shown != k) return shown;
        if (k.rolls() && shown.rolls()) {
            others = 0;
            weak &= rider;
            // A single sure two-wheeler is enough: called a bus it would lose the careful limits.
            boolean against = k.group == Kind.Group.CYCLE && guess != null && guess.group == Kind.Group.VEHICLE;
            roll(k, against || (guess == Kind.CAR ? notCar : (guess == Kind.BUS || guess == Kind.TRUCK) && notBig));
        } else if (k.group == shown.group) {
            others = Math.max(0, others - 1);
            vote(k, false);
            show(LOST, Kind.plain(k.group));
        } else if (shown == Kind.OBJECT || shown == Kind.PERSON && k.group == Kind.Group.CYCLE) {
            // Now it is known; and a person with a two-wheeler is a rider.
            begin(k, rider);
        } else if (shown.group == Kind.Group.CYCLE && k == Kind.PERSON) {
            // Only the rider was seen this time.
            if (weak && ++others >= WALKS) begin(k);
        } else if (++others >= OTHER) {
            begin(k, rider);
        }
        return shown;
    }

    private void roll(Kind k, boolean against) {
        cycle = twoWheeler(k) ? Math.min(CYCLE_MOST, cycle + 1) : Math.max(0, cycle - CYCLE_FADES);
        vote(k, against);
        // A two-wheeler that was one from the first look needs no second one.
        show(shown == guess ? LOST : NEEDED, rolling());
    }

    private static boolean twoWheeler(Kind k) {
        return k.group == Kind.Group.CYCLE || k == Kind.VEHICLE_OR_CYCLE;
    }

    /** The plain word for what rolls. The careful limits stay as long as it can be a two-wheeler. */
    private Kind rolling() {
        return cycle > CYCLE_LEAST ? Kind.VEHICLE_OR_CYCLE : Kind.VEHICLE;
    }

    /** @param against its size rules out what was guessed */
    private void vote(Kind k, boolean against) {
        if (k.plain()) {
            votes = Math.max(0, votes - (against ? AGAINST : PLAIN));
        } else if (k == guess) {
            votes = Math.min(MOST, votes + 1);
        } else if (votes <= LOST || against) {
            guess = k;
            votes = 1;
        } else {
            votes--;
        }
    }

    private void show(float needed, Kind plain) {
        if (guess != null && votes >= needed) shown = guess;
        else if (votes < LOST || shown != guess) shown = plain;
    }
}
