/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;

import com.hadesvault.radar.Marks;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.road.RoadMarks;
import com.hadesvault.radar.core.road.RoadWatch;

/**
 * Thin lines over the painted lines of the own lane. Only the lines, in the plain colour of a seen thing: a filled or green
 * lane would look like a free way. Main thread; takes no memory while drawing.
 */
final class LanePainter {
    private static final int DARK = 0xB0101416;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] pieces = new float[4 * (RoadMarks.POINTS - 1)];
    private final RoadMarks marks = new RoadMarks();
    private final float dp;

    LanePainter(Context c) {
        dp = c.getResources().getDisplayMetrics().density;
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    /** The picture begins at 0, 0. @param pictureMs when it was taken */
    void draw(Canvas c, RoadWatch road, long pictureMs, float w, float h) {
        road.copyTo(marks);
        draw(c, marks.left, pictureMs, w, h);
        draw(c, marks.right, pictureMs, w, h);
    }

    private void draw(Canvas c, RoadMarks.Mark m, long pictureMs, float w, float h) {
        if (!m.fits(pictureMs)) return;
        for (int i = 0; i < RoadMarks.POINTS - 1; i++) {
            pieces[4 * i] = m.x(i) * w;
            pieces[4 * i + 1] = m.y(i) * h;
            pieces[4 * i + 2] = m.x(i + 1) * w;
            pieces[4 * i + 3] = m.y(i + 1) * h;
        }
        paint.setColor(DARK);
        paint.setStrokeWidth(4 * dp);
        c.drawLines(pieces, paint);
        paint.setColor(Marks.color(AlertLevel.NONE));
        paint.setStrokeWidth(2 * dp);
        c.drawLines(pieces, paint);
    }
}
