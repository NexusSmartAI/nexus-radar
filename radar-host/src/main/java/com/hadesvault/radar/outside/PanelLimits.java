/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import com.hadesvault.radar.client.RadarContract;

/** Limits for values that come from other apps. */
final class PanelLimits {
    /** No name of a theme is longer. */
    static final int THEME = 20;
    /** Panels at the same time, each of another app. */
    static final int PANELS = 3;

    private PanelLimits() {
    }

    static boolean size(int width, int height) {
        return width >= RadarContract.MIN_SIDE && height >= RadarContract.MIN_SIDE && width <= RadarContract.MAX_SIDE
                && height <= RadarContract.MAX_SIDE && (long) width * height <= RadarContract.MAX_PIXELS;
    }

    /**
     * The name an app gives itself, for the approval question. It must not be able to look like a part of the question:
     * no line breaks, no invisible or direction signs, not long.
     */
    static String label(CharSequence raw) {
        if (raw == null) return "";
        StringBuilder out = new StringBuilder();
        String s = raw.toString();
        for (int i = 0; i < s.length() && out.length() < 40; ) {
            int c = s.codePointAt(i);
            i += Character.charCount(c);
            int type = Character.getType(c);
            boolean bad = type == Character.CONTROL || type == Character.FORMAT || type == Character.SURROGATE
                    || type == Character.PRIVATE_USE || type == Character.UNASSIGNED;
            boolean space = Character.isWhitespace(c) || Character.isSpaceChar(c);
            if (bad && !space) continue;
            if (!space) out.appendCodePoint(c);
            else if (out.length() > 0 && out.charAt(out.length() - 1) != ' ') out.append(' ');
        }
        return out.toString().trim();
    }
}
