/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;

import com.hadesvault.radar.Marks;
import com.hadesvault.radar.Names;
import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.detect.Tracker;
import com.hadesvault.radar.core.feature.AlertLevel;

/**
 * Draws a box around each found thing, with its name above, over a large live picture. Dark lines around the coloured ones and
 * filled plates keep it readable on any picture and in the sun. Main thread; takes no memory while drawing.
 */
final class BoxPainter {
    /** Text size, sp. */
    private static final int TEXT = 22;
    private static final int DARK = 0xFF101416;
    /** Share of the height of the picture from which on a thing counts as near, see {@link Kind#sizeFactor}. */
    static final float NEAR = 0.35f;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint plate = new Paint();
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String[] names = new String[Kind.values().length];
    private final float[] nameWidths = new float[names.length];
    private final float[] boxes = new float[Tracker.MAX * 4];
    private final float[] widths = new float[Tracker.MAX];
    private final NamePlan plan = new NamePlan();
    private final float dp;
    private final float pad;
    private final float height;
    private final float base;
    private final boolean named;

    /** @param named false for a small picture: only the boxes */
    BoxPainter(Context c, boolean named) {
        this.named = named;
        dp = c.getResources().getDisplayMetrics().density;
        pad = 7 * dp;
        line.setStyle(Paint.Style.STROKE);
        text.setTextSize(Look.sp(c, TEXT));
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        Paint.FontMetrics m = text.getFontMetrics();
        height = m.descent - m.ascent + 2 * dp;
        base = dp - m.ascent;
        for (Kind k : Kind.values()) {
            names[k.ordinal()] = c.getString(Names.of(k));
            nameWidths[k.ordinal()] = text.measureText(names[k.ordinal()]) + 2 * pad;
        }
    }

    /** See {@link NamePlan#keepFree}. */
    void keepFree(float right, float bottom, float margin) {
        plan.keepFree(right, bottom, margin);
    }

    /** The one of an alert, and at least the one of "seen" for a near person, vehicle or animal. */
    static AlertLevel look(AlertLevel level, Kind kind, float height) {
        return level == AlertLevel.NONE && kind.moves() && height * kind.sizeFactor >= NEAR ? AlertLevel.NOTICE : level;
    }

    /** The picture begins at 0, 0. @param pictureMs when it was taken */
    void draw(Canvas c, BoxPlaces places, long pictureMs, float w, float h) {
        Scene s = places.scene();
        float strength = places.strength(pictureMs);
        if (s.count == 0 || strength == 0) return;
        for (int i = 0; i < s.count; i++) {
            for (int k = 0; k < 4; k++) boxes[i * 4 + k] = s.boxes[i * 4 + k] * (k % 2 == 0 ? w : h);
            widths[i] = nameWidths[s.kinds[i].ordinal()];
        }
        if (named) plan.place(s.count, boxes, widths, height, w, h);
        // The most urgent one comes first in the scene, so it is drawn last and nothing covers it.
        for (int i = s.count - 1; i >= 0; i--) {
            int alpha = alpha(strength * s.strength(i));
            AlertLevel look = look(s.levels[i], s.kinds[i], (boxes[i * 4 + 3] - boxes[i * 4 + 1]) / h);
            float wide = (look == AlertLevel.NONE ? 2.5f : look == AlertLevel.NOTICE ? 3.5f : 5.5f) * dp * (named ? 1 : 0.5f);
            box(c, i, wide + 2 * dp, DARK & 0xFFFFFF | alpha(strength * s.strength(i) * 2 / 3), w, h);
            box(c, i, wide, Marks.color(look) & 0xFFFFFF | alpha, w, h);
        }
        if (!named) return;
        for (int i = s.count - 1; i >= 0; i--) {
            if (!plan.shown[i]) continue;
            AlertLevel look = look(s.levels[i], s.kinds[i], (boxes[i * 4 + 3] - boxes[i * 4 + 1]) / h);
            plate.setColor(Marks.color(look) & 0xFFFFFF | alpha(strength * s.strength(i)));
            c.drawRect(plan.left[i], plan.top[i], plan.left[i] + widths[i], plan.top[i] + height, plate);
            text.setColor(DARK);
            c.drawText(names[s.kinds[i].ordinal()], plan.left[i] + pad, plan.top[i] + base, text);
        }
    }

    private static int alpha(float strength) {
        return (int) (strength * 255) << 24;
    }

    /** The whole line stays inside of the picture. */
    private void box(Canvas c, int i, float wide, int color, float w, float h) {
        line.setStrokeWidth(wide);
        line.setColor(color);
        float in = wide / 2;
        c.drawRect(Math.max(in, boxes[i * 4]), Math.max(in, boxes[i * 4 + 1]), Math.min(w - in, boxes[i * 4 + 2]),
                Math.min(h - in, boxes[i * 4 + 3]), line);
    }
}
