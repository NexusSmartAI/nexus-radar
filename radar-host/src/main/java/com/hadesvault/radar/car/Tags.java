/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import com.hadesvault.radar.Watch;
import com.hadesvault.radar.core.source.Place;

/**
 * A short word below a near thing, but only where it covers nothing: no other thing, no other word, not the own car. A word
 * without room is left out, because the figure says the same. No Android classes, and no new memory after the first call.
 */
final class Tags {
    private static final int MOST = 24;
    /** Free ground around a new word. One that is there already may use it up, so that it does not blink. */
    private static final float FREE = 6;

    final String[] text = new String[MOST];
    final float[] left = new float[MOST];
    final float[] top = new float[MOST];
    final float[] width = new float[MOST];
    int count;
    /** Of all texts and of their plates, in units. */
    float size;
    float height;
    /** Between the plate and the word. */
    float pad;

    /** @param names by the order of Kind */
    void place(Pen p, Stage s, CarState state, Things things, String[] names) {
        count = 0;
        // There a thing is only a symbol, and a word would be bigger than the thing.
        if (s.little) return;
        size = Math.max(s.least, s.text * 0.75f);
        height = size * 1.25f;
        pad = size * 0.3f;
        // The most urgent things come first.
        for (int i = 0; i < things.count && count < MOST; i++) {
            Things.Thing t = things.all[i];
            boolean before = t.tagged;
            t.tagged = false;
            // Else the word that the side is only partly watched stands there.
            if (!t.named || state.side(t.place).watch == Watch.PARTLY) continue;
            String name = names[t.kind.ordinal()];
            float w = p.textWidth(name, size) + 2 * pad;
            float x = t.x - w / 2;
            float y = t.y + t.halfH - 3;
            // A long word at a narrow thing right beside the own car goes a little away from the car.
            if (t.place == Place.LEFT) x = Math.min(x, -Stage.CAR_SIDE - FREE - w);
            if (t.place == Place.RIGHT) x = Math.max(x, Stage.CAR_SIDE + FREE);
            x = Math.max(s.left + 2, Math.min(s.right - w - 2, x));
            if (y + height > s.bottom - 2 || !free(s, things, i, x, y, w, before ? 0 : FREE - 1)) continue;
            t.tagged = true;
            text[count] = name;
            left[count] = x;
            top[count] = y;
            width[count++] = w;
        }
    }

    private boolean free(Stage s, Things things, int own, float x, float y, float w, float more) {
        float l = x - more;
        float r = x + w + more;
        float b = y + height + more;
        if (l < Stage.CAR_SIDE && r > -Stage.CAR_SIDE && y < Stage.CAR_END && b > -Stage.CAR_END) return false;
        for (int i = 0; i < things.count; i++) {
            Things.Thing o = things.all[i];
            if (i != own && l < o.x + o.halfW && r > o.left() && y < o.y + o.halfH && b > o.top()) return false;
        }
        for (int i = 0; i < count; i++) {
            if (l < left[i] + width[i] && r > left[i] && y < top[i] + height && b > top[i]) return false;
        }
        for (int i = 0; i < things.more.length; i++) {
            float side = Things.moreSize(s);
            if (things.more[i] > 0 && l < things.moreX[i] + side && r > things.moreX[i] && y < things.moreY[i] + side
                    && b > things.moreY[i]) return false;
        }
        float side = Things.movedSize(s);
        return !things.moved || l >= things.movedX + side || r <= things.movedX || y >= things.movedY + side
                || b <= things.movedY;
    }
}
