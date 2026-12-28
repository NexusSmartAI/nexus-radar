/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

import com.hadesvault.radar.Marks;
import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.feature.AlertLevel;

/** Draws the seen objects over the picture. Allocates nothing while drawing. */
final class OverlayView extends View {
    private final Marks marks;
    private final Scene shown = new Scene();
    private final float dp;

    OverlayView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        marks = new Marks(c);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** @param scene null when its boxes are not up to date */
    void show(Scene scene) {
        if (scene == null && shown.count == 0) return;
        if (scene == null) shown.clear();
        else scene.copyTo(shown);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        marks.draw(canvas, shown, 0, 0, getWidth(), getHeight(), 40 * dp, 72 * dp, 2.5f * dp);
    }

    /** Border width in dp; the difference between two levels must not depend on colour only. */
    static int border(AlertLevel level) {
        return level == AlertLevel.DANGER ? 14 : level == AlertLevel.WARNING ? 8 : 0;
    }
}
