/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;


/** A text that was made to fit. Kept, because measuring and cutting need memory. No Android classes. */
final class Words {
    static final float LINE = 1.2f;
    private static final String CUT = "\u2026";

    final String[] lines = new String[2];
    int count;
    float size;
    /** Of the widest line. */
    float width;
    /** Not even the brief text had room. */
    boolean cut;

    private String text;
    private String brief;
    private float room;
    private float wanted;
    private float least;
    private int most;

    /**
     * First smaller, then on two lines, then the same with the brief text, and only then cut.
     *
     * @param least smallest size of a text
     * @param most  lines, 1 or 2
     */
    void fit(Pen p, String text, String brief, float room, float wanted, float least, int most) {
        if (text.equals(this.text) && brief.equals(this.brief) && room == this.room && wanted == this.wanted
                && least == this.least && most == this.most) return;
        this.text = text;
        this.brief = brief;
        this.room = room;
        this.wanted = wanted;
        this.least = least;
        this.most = most;
        cut = false;
        if (one(p, text) || most > 1 && two(p, text) || one(p, brief) || most > 1 && two(p, brief)) return;
        cut = true;
        size = least;
        int end = brief.length();
        while (end > 0 && p.textWidth(brief.substring(0, end) + CUT, size) > room) end--;
        put(p, brief.substring(0, end) + CUT, null);
    }

    float height() {
        return count * size * LINE;
    }

    private boolean one(Pen p, String s) {
        size = size(p.textWidth(s, wanted));
        if (size == 0) return false;
        put(p, s, null);
        return true;
    }

    /** Cut at the space that gives the shortest lines. */
    private boolean two(Pen p, String s) {
        float best = Float.MAX_VALUE;
        int at = -1;
        for (int i = s.indexOf(' '); i > 0; i = s.indexOf(' ', i + 1)) {
            float w = Math.max(p.textWidth(s.substring(0, i), wanted), p.textWidth(s.substring(i + 1), wanted));
            if (w >= best) continue;
            best = w;
            at = i;
        }
        size = at < 0 ? 0 : size(best);
        if (size == 0) return false;
        // Two lines must not need more height than the room for them has.
        size = Math.min(size, Math.max(least, wanted * 0.8f));
        put(p, s.substring(0, at), s.substring(at + 1));
        return true;
    }

    private float size(float w) {
        if (w <= room) return wanted;
        float fits = wanted * room / w * 0.995f;
        return fits >= least ? fits : 0;
    }

    private void put(Pen p, String first, String second) {
        lines[0] = first;
        lines[1] = second;
        count = second == null ? 1 : 2;
        width = p.textWidth(first, size);
        if (second != null) width = Math.max(width, p.textWidth(second, size));
    }

    /** Each line in the middle. @param middle of the height of all lines */
    void draw(Pen p, float x, float middle, int color) {
        for (int i = 0; i < count; i++) {
            float w = p.textWidth(lines[i], size);
            p.text(lines[i], x - w / 2, middle + (i - (count - 1) / 2f) * size * LINE, size, color);
        }
    }
}
