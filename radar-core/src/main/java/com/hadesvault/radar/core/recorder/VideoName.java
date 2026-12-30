/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.core.recorder;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Names of the recorder's videos, like N0000024_20260128_061840_3min.ts: a counter, then day and time of the first picture. */
final class VideoName {
    static final long UNKNOWN = -1;
    private static final Pattern FORM = Pattern.compile("[A-Za-z]{0,8}\\d*_?(\\d{8})_(\\d{6})(?:_[A-Za-z0-9]+)*\\.ts",
            Pattern.CASE_INSENSITIVE);

    private VideoName() {
    }

    static boolean fits(String name) {
        return FORM.matcher(name).matches();
    }

    /** Day and time as text, for the order; "" when it does not fit. The counter can start again, so it does not count. */
    static String order(String name) {
        Matcher m = FORM.matcher(name);
        return m.matches() ? m.group(1) + m.group(2) : "";
    }

    /** @return the clock time of the player in ms, or UNKNOWN */
    static long startMs(String name) {
        String s = order(name);
        if (s.isEmpty()) return UNKNOWN;
        Calendar c = new GregorianCalendar(number(s, 0, 4), number(s, 4, 6) - 1, number(s, 6, 8), number(s, 8, 10),
                number(s, 10, 12), number(s, 12, 14));
        return c.getTimeInMillis();
    }

    private static int number(String s, int from, int to) {
        return Integer.parseInt(s.substring(from, to));
    }
}
