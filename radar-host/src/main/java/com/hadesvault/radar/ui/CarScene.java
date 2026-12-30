/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

import com.hadesvault.radar.car.CarPainter;

/**
 * A still picture for an app that has Radar built in, to stand behind its own words while Radar shows nothing: the car from
 * above with unlit cameras, and nothing found. It is always dark, so the words over it must be light. It needs no Radar that
 * runs, opens nothing, and is drawn only when Android asks for it.
 */
public final class CarScene extends View {
    /** The dark ground, for example for what is around this view. */
    public static final int GROUND = CarPainter.GROUND;
    /** Colours for words over it, both easy to read. */
    public static final int TEXT = 0xFFF1ECFB;
    public static final int TEXT_DIM = 0xFFB3A6D1;

    private final CarPainter painter;
    private float dim = 0.45f;

    public CarScene(Context c) {
        super(c);
        painter = new CarPainter(c, false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** @param share 0 for the full colours, 1 for the ground alone; 0.45 at first */
    public void setDim(float share) {
        dim = Math.max(0, Math.min(1, share));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (getWidth() == 0 || getHeight() == 0) return;
        painter.still(canvas, getWidth(), getHeight());
        canvas.drawColor(Math.round(dim * 255) << 24 | GROUND & 0xFFFFFF);
    }
}
