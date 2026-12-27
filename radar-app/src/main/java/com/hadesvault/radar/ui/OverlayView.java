package com.hadesvault.radar.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

import com.hadesvault.radar.Names;
import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.detect.Kind;
import com.hadesvault.radar.core.feature.AlertLevel;

/** Draws the boxes of the seen objects over the picture. Allocates nothing while drawing. */
final class OverlayView extends View {
    // Colours on a camera picture, the same by day and night. Text stands on its own dark plate.
    private static final int SEEN = 0xFFEEF1F2;
    private static final int NOTICE = 0xFF7AB8FF;
    private static final int WARNING = 0xFFF2C14E;
    private static final int DANGER = 0xFFFF5449;
    static final int PLATE = 0xD9101416;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint plate = new Paint();
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String[] names;
    private final float[] nameWidths;
    private final Scene shown = new Scene();
    private final float dp;

    OverlayView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        plate.setColor(PLATE);
        text.setTextSize(Look.sp(c, Look.TEXT));
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        Kind[] kinds = Kind.values();
        names = new String[kinds.length];
        nameWidths = new float[kinds.length];
        for (Kind k : kinds) {
            names[k.ordinal()] = c.getString(Names.of(k));
            nameWidths[k.ordinal()] = text.measureText(names[k.ordinal()]);
        }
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
        float w = getWidth();
        float h = getHeight();
        float textTop = -text.ascent();
        float plateHeight = textTop + text.descent() + 4 * dp;
        line.setStrokeWidth(3 * dp);
        for (int i = 0; i < shown.count; i++) {
            float left = shown.boxes[i * 4] * w;
            float top = shown.boxes[i * 4 + 1] * h;
            float right = shown.boxes[i * 4 + 2] * w;
            float bottom = shown.boxes[i * 4 + 3] * h;
            int color = color(shown.levels[i]);
            line.setColor(color);
            canvas.drawRect(left, top, right, bottom, line);
            int k = shown.kinds[i].ordinal();
            float width = nameWidths[k] + 12 * dp;
            float x = Math.max(0, Math.min(left, w - width));
            float y = Math.max(0, top - plateHeight);
            canvas.drawRect(x, y, x + width, y + plateHeight, plate);
            text.setColor(color);
            canvas.drawText(names[k], x + 6 * dp, y + 2 * dp + textTop, text);
        }
    }

    static int color(AlertLevel level) {
        switch (level) {
            case NOTICE: return NOTICE;
            case WARNING: return WARNING;
            case DANGER: return DANGER;
            default: return SEEN;
        }
    }

    /** Border width in dp; the difference between two levels must not depend on colour only. */
    static int border(AlertLevel level) {
        return level == AlertLevel.DANGER ? 14 : level == AlertLevel.WARNING ? 8 : 0;
    }
}
