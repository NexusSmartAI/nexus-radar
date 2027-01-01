/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

/**
 * A sign stands on a post above its place on the road, and the mark on the road never moves. The post gets shorter in front of a vehicle
 * and leans aside, so that the vehicle stays easy to recognise, and beside a two-wheeler it leans farther: a rider is never covered.
 * All of it grows from nothing and is made softly, so no sign jumps. No Android classes, and no new memory.
 */
final class Posts {
    /** Length of a post, as a share of half the sign. */
    private static final float LONG = 1.5f;
    /** So much bigger is what it covers with its lines. */
    private static final float LINES = 1.32f;

    private Posts() {
    }

    /** Half the size of the sign, in pixels. */
    static float half(Things.Thing t, Stage s, Light light) {
        float near = Math.max(0.9f, Math.min(1.1f, s.eye.metre(t.y) / s.eye.metre(0)));
        return s.sign * near * Form.size(t.kind) * (1 + (light.about(t) ? light.bigger : 0));
    }

    /**
     * Also draws together where the signs belong and where they were.
     *
     * @param part of the way that is left
     * @return whether one of them still moves
     */
    static boolean place(Things.Thing[] all, int count, Stage s, Light light, float part) {
        boolean any = false;
        for (int i = 0; i < count; i++) if (all[i].form.sign()) aim(all[i], all, count, s, light);
        for (int i = 0; i < count; i++) {
            if (!all[i].form.sign()) continue;
            for (int k = i + 1; k < count; k++) if (all[k].form.sign()) apart(all[i], all[k], s, light);
        }
        for (int i = 0; i < count; i++) {
            Things.Thing t = all[i];
            if (!t.form.sign()) continue;
            if (Float.isNaN(t.up) || Math.abs(t.toUp - t.up) + Math.abs(t.toLean - t.lean) < 0.7f) {
                t.up = t.toUp;
                t.lean = t.toLean;
                continue;
            }
            t.up += (t.toUp - t.up) * part;
            t.lean += (t.toLean - t.lean) * part;
            any = true;
        }
        return any;
    }

    private static void aim(Things.Thing t, Things.Thing[] all, int count, Stage s, Light light) {
        Eye e = s.eye;
        float r = half(t, s, light);
        boolean urgent = light.about(t);
        float whole = r * (urgent ? 1.27f : 1);
        float x = e.x(t.x, t.y, 0);
        float y = e.y(t.y, 0);
        float base = r * LONG;
        float least = r * (urgent ? 1 : 0.85f);
        float up = base;
        float lean = 0;
        float rider = 0;
        for (int i = 0; i < count; i++) {
            Things.Thing v = all[i];
            if (v.form != Form.TWO || v.carried) continue;
            float more = Figures.bigger(s, v.form, v.y, v.wide);
            float l = e.x(v.x - v.halfW * more, v.y, 0);
            float right = e.x(v.x + v.halfW * more, v.y, 0);
            float dx = Math.max(0, Math.max(l - x, x - right));
            float dy = Math.max(0, Math.max(e.y(v.y, 1.6f) - y, y - e.y(v.y - v.halfL, 0)));
            rider = Math.max(rider, Light.soft((r * 2.1f - (float) Math.hypot(dx, dy)) / (r * 0.6f)) * v.there);
        }
        for (int i = 0; i < count; i++) {
            Things.Thing v = all[i];
            if (v.form.sign() || v.form == Form.LONG || v.carried) continue;
            float half = v.halfW * e.metre(v.y);
            float top = e.y(v.y + v.halfL, v.form.high);
            float bottom = e.y(v.y - v.halfL, 0);
            float dx = x - e.x(v.x, v.y, v.form.high / 2);
            float middle = y - base;
            float wide = half + whole - Math.abs(dx);
            float high = Math.min(bottom, middle + whole) - Math.max(top, middle - whole);
            if (wide <= 0 || high <= 0) continue;
            float by = Light.soft(high / (r * 0.7f)) * v.there;
            float across = Light.soft(wide / (r * 0.9f));
            up = Math.min(up, base - across * by * clamp(bottom - (bottom - top) * 0.36f - (middle - whole), 0, base - least));
            lean += (1 - rider) * clamp(dx / (half * (v.form == Form.TWO ? 0.3f : 0.8f)), -1, 1) * Math.min(wide, r) * by;
        }
        t.toUp = up + (base - up) * rider;
        t.toLean = clamp(lean, -r, r) + rider * clamp(-t.x / 1.2f, -1, 1) * r * 1.6f;
        // All of it stays on the surface.
        t.toLean = clamp(x + t.toLean, r * 1.2f, s.width - r * 1.2f) - x;
        t.toUp = Math.min(t.toUp, Math.max(0, y - r * 1.2f));
    }

    /** Two signs close together: the farther one gets the longer post. */
    private static void apart(Things.Thing a, Things.Thing b, Stage s, Light light) {
        float ra = half(a, s, light);
        float rb = half(b, s, light);
        float need = (ra + rb) * LINES;
        float dx = s.eye.x(a.x, a.y, 0) + a.toLean - s.eye.x(b.x, b.y, 0) - b.toLean;
        if (Math.abs(dx) >= need) return;
        float high = (float) Math.sqrt(need * need - dx * dx);
        float way = s.eye.y(b.y, 0) - b.toUp - s.eye.y(a.y, 0) + a.toUp;
        float share = Light.soft((a.y - b.y + 0.6f) / 1.2f);
        float there = Math.min(a.there, b.there);
        a.toUp += clamp(high - way, 0, ra * 2.4f) * share * there;
        b.toUp += clamp(high + way, 0, rb * 2.4f) * (1 - share) * there;
    }

    private static float clamp(float v, float least, float most) {
        return Math.max(least, Math.min(most, v));
    }
}
