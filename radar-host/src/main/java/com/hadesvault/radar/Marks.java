/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;

import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.feature.AlertLevel;

/**
 * Draws the seen objects over a picture: a box and a symbol on a dark plate. The same on Radar's screen, in the panel, in
 * the window and in the widget. One object for each thread. Allocates nothing while drawing.
 */
public final class Marks {
    // Colours on a camera picture, the same by day and night. Text and symbols stand on their own dark plate.
    public static final int PLATE = 0xD9101416;
    private static final int SEEN = 0xFFEEF1F2;
    private static final int NOTICE = 0xFF7AB8FF;
    private static final int WARNING = 0xFFF2C14E;
    private static final int DANGER = 0xFFFF5449;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint plate = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final MarkSpot spot = new MarkSpot();
    private final Symbols symbols;

    public Marks(Context c) {
        symbols = new Symbols(c);
        line.setStyle(Paint.Style.STROKE);
        plate.setColor(PLATE);
    }

    public static int color(AlertLevel level) {
        switch (level) {
            case NOTICE: return NOTICE;
            case WARNING: return WARNING;
            case DANGER: return DANGER;
            default: return SEEN;
        }
    }

    /** Width of the lines; the difference between two levels must not depend on colour only. */
    private static float width(AlertLevel level) {
        switch (level) {
            case NOTICE: return 1.4f;
            case WARNING: return 2.2f;
            case DANGER: return 3.2f;
            default: return 1;
        }
    }

    /**
     * @param x     and y: the upper left corner of the picture
     * @param least smallest side of a symbol
     * @param most  biggest side of a symbol
     * @param thin  width of the thinnest line
     */
    public void draw(Canvas c, Scene s, float x, float y, float w, float h, float least, float most, float thin) {
        c.save();
        c.translate(x, y);
        // The most urgent object comes first in the scene, so it is drawn last and nothing covers it.
        for (int i = s.count - 1; i >= 0; i--) {
            AlertLevel level = s.levels[i];
            line.setColor(color(level));
            line.setAlpha((int) (255 * s.strength(i)));
            line.setStrokeWidth(thin * width(level));
            float l = s.boxes[i * 4] * w;
            float t = s.boxes[i * 4 + 1] * h;
            float r = s.boxes[i * 4 + 2] * w;
            float b = s.boxes[i * 4 + 3] * h;
            c.drawRect(l, t, r, b, line);
            spot.place(l, t, r, b, w, h, least, most);
            float round = spot.size * 0.16f;
            c.drawRoundRect(spot.left, spot.top, spot.left + spot.size, spot.top + spot.size, round, round, plate);
            symbols.draw(c, s.kinds[i].ordinal(), spot.left, spot.top, spot.size);
            if (level != AlertLevel.NONE) {
                c.drawRoundRect(spot.left, spot.top, spot.left + spot.size, spot.top + spot.size, round, round, line);
            }
        }
        c.restore();
    }

    /** One symbol on its own, for the line with the alert. */
    public void symbol(Canvas c, int symbol, float left, float top, float size) {
        symbols.draw(c, symbol, left, top, size);
    }
}
