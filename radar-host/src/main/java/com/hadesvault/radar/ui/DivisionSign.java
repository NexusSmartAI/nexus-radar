/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import com.hadesvault.radar.core.layout.Layout;
import com.hadesvault.radar.core.layout.ViewPart;

/** A small drawing of a divided picture. */
final class DivisionSign extends View {
    private static final float WIDE = 16f / 9;

    private final Layout layout;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;

    DivisionSign(Context c, Layout layout, int colorRes) {
        super(c);
        this.layout = layout;
        dp = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(2 * dp);
        line.setColor(Look.color(colorRes));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float h = Math.min(getHeight() - 4 * dp, (getWidth() - 4 * dp) / WIDE);
        float w = h * WIDE;
        float x = (getWidth() - w) / 2;
        float y = (getHeight() - h) / 2;
        float in = 1.5f * dp;
        for (ViewPart v : layout.views) {
            int[] p = v.thousandths();
            canvas.drawRoundRect(x + p[0] * w / 1000 + in, y + p[1] * h / 1000 + in, x + p[2] * w / 1000 - in,
                    y + p[3] * h / 1000 - in, 2 * dp, 2 * dp, line);
        }
    }
}
