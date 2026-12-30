/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.car;

import java.util.Map;
import java.util.TreeMap;

/**
 * Which value of the turn signal means which side. Nobody has told us, so it is learned: a real turn of the car gives its value
 * one vote. Three votes without a contradiction are enough. A contradiction takes back all that was learned about the value.
 */
final class TurnSides {
    static final int ENOUGH = 3;
    /** A signal has only a few values. Something with more of them is no turn signal. */
    private static final int MOST = 6;

    /** Votes for the right side; below 0 for the left one. */
    private final Map<String, Integer> votes = new TreeMap<>();

    /** The text of {@link #toString()}; anything damaged in it is left out. */
    static TurnSides of(String text) {
        TurnSides out = new TurnSides();
        if (text == null) return out;
        for (String item : text.split(",")) {
            int at = item.indexOf('=');
            if (at < 1 || !plain(item.substring(0, at)) || out.votes.size() == MOST) continue;
            try {
                int n = Integer.parseInt(item.substring(at + 1));
                if (n != 0 && Math.abs(n) <= ENOUGH) out.votes.put(item.substring(0, at), n);
            } catch (NumberFormatException e) {
                // Left out.
            }
        }
        return out;
    }

    void vote(String value, boolean right) {
        if (!plain(value)) return;
        Integer before = votes.get(value);
        int step = right ? 1 : -1;
        if (before == null) {
            if (votes.size() < MOST) votes.put(value, step);
        } else if (before > 0 != right) {
            votes.remove(value);
        } else {
            votes.put(value, Math.max(-ENOUGH, Math.min(ENOUGH, before + step)));
        }
    }

    /** LEFT, RIGHT, or ON while the side is not known. */
    Turn side(String value) {
        Turn mine = known(votes.get(value));
        if (mine == Turn.ON) return mine;
        // A player that only says "on" has one value for both sides. So a side needs a second value that stands for the other one.
        boolean other = false;
        for (Map.Entry<String, Integer> e : votes.entrySet()) {
            if (e.getKey().equals(value)) continue;
            Turn its = known(e.getValue());
            // Two values for the same side: at least one of them was learned wrongly.
            if (its == mine) return Turn.ON;
            other |= its != Turn.ON;
        }
        return other ? mine : Turn.ON;
    }

    private static Turn known(Integer votes) {
        if (votes == null || Math.abs(votes) < ENOUGH) return Turn.ON;
        return votes > 0 ? Turn.RIGHT : Turn.LEFT;
    }

    private static boolean plain(String value) {
        return value.matches("[A-Za-z0-9_-]{1,12}");
    }

    /** Such as "1=-3,2=2". */
    @Override
    public String toString() {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, Integer> e : votes.entrySet()) {
            if (out.length() > 0) out.append(',');
            out.append(e.getKey()).append('=').append(e.getValue());
        }
        return out.toString();
    }
}
