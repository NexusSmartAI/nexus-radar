/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

/** A text that was made to fit. Kept, because measuring and cutting need memory. No Android classes. */
final class Words {
    static final float LINE = 1.2f;
    private static final String CUT = "\u2026";

    private static final int MOST = 4;

    final String[] lines = new String[MOST];
    private final int[] cuts = new int[MOST];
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
    private float least, asked;
    private int most;

    /**
     * First smaller, then on more lines, then the same with the brief text, and only then cut.
     *
     * @param least smallest size of a text
     * @param most  lines, 1 to 4
     */
    void fit(Pen p, String text, String brief, float room, float wanted, float least, int most) {
        fit(p, text, brief, room, wanted, least, least, most);
    }

    /** @param nice more lines are better than a smaller size than this one */
    void fit(Pen p, String text, String brief, float room, float wanted, float nice, float least, int most) {
        if (text.equals(this.text) && brief.equals(this.brief) && room == this.room && Math.max(wanted, least) == this.wanted
                && least == asked && most == this.most) return;
        this.text = text;
        this.brief = brief;
        this.room = room;
        this.wanted = Math.max(wanted, least);
        this.least = least;
        this.most = most;
        asked = least;
        cut = false;
        this.least = Math.max(nice, least);
        for (int i = 1; i <= most; i++) if (fits(p, text, i)) return;
        this.least = least;
        for (int i = 1; i <= most; i++) if (fits(p, text, i)) return;
        for (int i = 1; i <= most; i++) if (fits(p, brief, i)) return;
        cut = true;
        size = least;
        int end = brief.length();
        while (end > 0 && p.textWidth(brief.substring(0, end) + CUT, size) > room) end--;
        count = 1;
        lines[0] = brief.substring(0, end) + CUT;
        width = p.textWidth(lines[0], size);
    }

    float height() {
        return count * size * LINE;
    }

    private boolean fits(Pen p, String s, int n) {
        size = n == 1 ? size(p.textWidth(s, wanted)) : 0;
        cuts[0] = s.length();
        if (n > 1) {
            float w = split(p, s, 0, n, 0, Float.MAX_VALUE);
            // More lines must not need more height than the room for them has.
            if (w < Float.MAX_VALUE) size = Math.min(size(w), Math.max(least, wanted * 0.8f));
        }
        if (size == 0) return false;
        count = n;
        width = 0;
        for (int i = 0, from = 0; i < n; from = cuts[i++] + 1) {
            lines[i] = s.substring(from, cuts[i]);
            width = Math.max(width, p.textWidth(lines[i], size));
        }
        return true;
    }

    /** Cuts at the spaces that give the shortest lines. @return the width of the widest one, or the limit when all are wider */
    private float split(Pen p, String s, int from, int n, int line, float limit) {
        if (n == 1) {
            float w = p.textWidth(s.substring(from), wanted);
            if (w < limit) cuts[line] = s.length();
            return Math.min(w, limit);
        }
        float best = limit;
        int at = -1;
        for (int i = s.indexOf(' ', from); i > 0; i = s.indexOf(' ', i + 1)) {
            float w = p.textWidth(s.substring(from, i), wanted);
            if (w >= best) break;
            float all = Math.max(w, split(p, s, i + 1, n - 1, line + 1, best));
            if (all >= best) continue;
            best = all;
            at = i;
        }
        if (at < 0) return limit;
        // The cuts behind this one are those of the last try, not of the best.
        split(p, s, at + 1, n - 1, line + 1, Float.MAX_VALUE);
        cuts[line] = at;
        return best;
    }

    private float size(float w) {
        if (w <= room) return wanted;
        float fits = wanted * room / w * 0.995f;
        return fits >= least ? fits : 0;
    }

    /** Each line in the middle. @param middle of the height of all lines */
    void draw(Pen p, float x, float middle, int color) {
        for (int i = 0; i < count; i++) {
            float w = p.textWidth(lines[i], size);
            p.text(lines[i], x - w / 2, middle + (i - (count - 1) / 2f) * size * LINE, size, color);
        }
    }

    /** From this edge on. @param top of the first line. @return the lower edge of the last one */
    float left(Pen p, float x, float top, int color) {
        for (int i = 0; i < count; i++) p.text(lines[i], x, top + (i + 0.5f) * size * LINE, size, color);
        return top + height();
    }
}
