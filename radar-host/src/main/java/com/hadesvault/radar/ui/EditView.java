/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;

import com.hadesvault.radar.host.R;
import com.hadesvault.radar.core.Zone;
import com.hadesvault.radar.core.source.SourceConfig;

/** Lies over the picture in the set-up and lets a finger move the area, the lines or the screen part. */
final class EditView extends View {
    // On a camera picture, the same by day and night: a light line on a dark one.
    private static final int LIGHT = 0xFFEEF1F2;
    private static final int DARK = 0xB3101416;
    private static final int SHADE = 0x8C101416;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final float dp;
    private final Runnable changed;
    private final Runnable done;
    private SourceConfig config;
    private SetUpSteps.Step step;
    private Drag drag;

    /** @param changed while the finger moves. @param done when it has gone up */
    EditView(Context c, Runnable changed, Runnable done) {
        super(c);
        this.changed = changed;
        this.done = done;
        dp = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        // Everything can also be done with the buttons beside the picture.
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** @param config the object that the user changes, not a copy */
    void edit(SourceConfig config, SetUpSteps.Step step) {
        this.config = config;
        this.step = step;
        drag = null;
        invalidate();
    }

    @Override
    @SuppressLint("ClickableViewAccessibility")
    public boolean onTouchEvent(MotionEvent e) {
        if (config == null) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                drag = Drag.start(step, config, e.getX(), e.getY(), getWidth(), getHeight(), 40 * dp);
                return drag != null;
            case MotionEvent.ACTION_MOVE:
                if (drag == null) return false;
                drag.move(config, e.getX(), e.getY(), getWidth(), getHeight());
                changed.run();
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (drag == null) return false;
                drag = null;
                done.run();
                invalidate();
                return true;
            default:
                return true;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (config == null) return;
        float w = getWidth();
        float h = getHeight();
        SourceConfig framed = SetUpSteps.framed(config, step);
        shape.rewind();
        if (step == SetUpSteps.Step.AREA) {
            Zone z = config.zone();
            shape.moveTo(z.leftAt(z.top) * w, z.top * h);
            shape.lineTo(z.rightAt(z.top) * w, z.top * h);
            shape.lineTo(z.rightAt(1) * w, h);
            shape.lineTo(z.leftAt(1) * w, h);
            shape.close();
            outline(canvas);
        } else if (step == SetUpSteps.Step.PART || step == SetUpSteps.Step.ANCHOR) {
            float left = framed.partLeft * w / 1000;
            float top = framed.partTop * h / 1000;
            float right = framed.partRight * w / 1000;
            float bottom = framed.partBottom * h / 1000;
            fill.setColor(SHADE);
            canvas.drawRect(0, 0, w, top, fill);
            canvas.drawRect(0, bottom, w, h, fill);
            canvas.drawRect(0, top, left, bottom, fill);
            canvas.drawRect(right, top, w, bottom, fill);
            shape.addRect(left, top, right, bottom, Path.Direction.CW);
            outline(canvas);
        } else if (step == SetUpSteps.Step.LINES) {
            if (config.horizon != SourceConfig.NO_LINE) row(canvas, config.horizon * h / 100, w);
            if (config.markRow != SourceConfig.NO_LINE) row(canvas, config.markRow * h / 100, w);
        }
        for (int i = 0; i < GRIPS.length; i++) {
            Drag.Grip g = GRIPS[i];
            if (!Drag.shown(g, step, config)) continue;
            float x = Drag.handleX(g, framed) * w;
            float y = Drag.handleY(g, framed) * h;
            fill.setColor(DARK);
            canvas.drawCircle(x, y, 15 * dp, fill);
            fill.setColor(drag != null && drag.grip == g ? getContext().getColor(R.color.accent) : LIGHT);
            canvas.drawCircle(x, y, 11 * dp, fill);
        }
    }

    private static final Drag.Grip[] GRIPS = Drag.Grip.values();

    private void row(Canvas canvas, float y, float w) {
        shape.rewind();
        shape.moveTo(0, y);
        shape.lineTo(w, y);
        outline(canvas);
    }

    private void outline(Canvas canvas) {
        line.setColor(DARK);
        line.setStrokeWidth(6 * dp);
        canvas.drawPath(shape, line);
        line.setColor(LIGHT);
        line.setStrokeWidth(2.5f * dp);
        canvas.drawPath(shape, line);
    }
}
