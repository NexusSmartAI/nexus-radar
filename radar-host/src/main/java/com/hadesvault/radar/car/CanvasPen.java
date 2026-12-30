/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;

import com.hadesvault.radar.Symbols;

/** Draws with a Canvas. One object for each thread. Only {@link #glow} needs new memory, and a dash of a new width. */
final class CanvasPen implements Pen {
    private static final int DASHES = 6;

    private final Context context;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Path[] shapes = new Path[Shape.values().length];
    private final Path area = new Path();
    private final DashPathEffect lane = new DashPathEffect(new float[]{56, 40}, 0);
    private final DashPathEffect[] dashes = new DashPathEffect[DASHES];
    private final float[] dashWidths = new float[DASHES];
    private int nextDash;
    /** Loaded when the first one is drawn: the still picture has none. */
    private Symbols symbols;
    private Canvas canvas;

    CanvasPen(Context c) {
        context = c;
        fill.setDither(true);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        for (Shape s : Shape.values()) {
            Path p = new Path();
            Outline.read(s.path, new Outline() {
                @Override
                public void move(float x, float y) {
                    p.moveTo(x, y);
                }

                @Override
                public void line(float x, float y) {
                    p.lineTo(x, y);
                }

                @Override
                public void curve(float x1, float y1, float x2, float y2, float x, float y) {
                    p.cubicTo(x1, y1, x2, y2, x, y);
                }

                @Override
                public void close() {
                    p.close();
                }
            });
            shapes[s.ordinal()] = p;
        }
    }

    void on(Canvas c) {
        canvas = c;
    }

    @Override
    public void push(float x, float y, float scale, boolean quarter) {
        canvas.save();
        canvas.translate(x, y);
        if (quarter) canvas.rotate(90);
        canvas.scale(scale, scale);
    }

    @Override
    public void pop() {
        canvas.restore();
    }

    @Override
    public void fill(Shape s, int color) {
        fill.setColor(color);
        canvas.drawPath(shapes[s.ordinal()], fill);
    }

    @Override
    public void stroke(Shape s, int color, float width) {
        canvas.drawPath(shapes[s.ordinal()], line(color, width, null));
    }

    @Override
    public void circle(float x, float y, float r, int color, float width) {
        canvas.drawCircle(x, y, r, paint(color, width, false));
    }

    @Override
    public void box(float l, float t, float r, float b, float round, int color, float width, boolean dashed) {
        canvas.drawRoundRect(l, t, r, b, round, round, paint(color, width, dashed));
    }

    @Override
    public void area(float[] corners, int color, float width) {
        canvas.drawPath(path(corners), paint(color, width, false));
    }

    @Override
    public void glow(float[] corners, float x, float y, float radius, int near, int far) {
        fill.setColor(0xFFFFFFFF);
        fill.setShader(new RadialGradient(x, y, radius, new int[]{near, far}, new float[]{0.1f, 1}, Shader.TileMode.CLAMP));
        canvas.drawPath(path(corners), fill);
        fill.setShader(null);
    }

    @Override
    public void hatch(float[] corners, float gap, int color, float width) {
        float l = Float.MAX_VALUE;
        float t = Float.MAX_VALUE;
        float r = -Float.MAX_VALUE;
        float b = -Float.MAX_VALUE;
        for (int i = 0; i < corners.length; i += 2) {
            l = Math.min(l, corners[i]);
            r = Math.max(r, corners[i]);
            t = Math.min(t, corners[i + 1]);
            b = Math.max(b, corners[i + 1]);
        }
        canvas.save();
        canvas.clipPath(path(corners));
        line(color, width, null);
        for (float x = l - (b - t); x < r; x += gap) canvas.drawLine(x, b, x + b - t, t, line);
        canvas.restore();
    }

    @Override
    public void lane(float x, float top, float bottom, int color, float width) {
        // Dashes with flat ends, as on the road.
        Paint p = line(color, width, lane);
        p.setStrokeCap(Paint.Cap.BUTT);
        canvas.drawLine(x, top, x, bottom, p);
        p.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override
    public void text(String s, float left, float middle, float size, int color) {
        text.setTextSize(size);
        text.setColor(color);
        canvas.drawText(s, left, middle - (text.ascent() + text.descent()) / 2, text);
    }

    @Override
    public float textWidth(String s, float size) {
        text.setTextSize(size);
        return text.measureText(s);
    }

    @Override
    public void symbol(int symbol, float left, float top, float size) {
        if (symbols == null) symbols = new Symbols(context);
        symbols.draw(canvas, symbol, left, top, size);
    }

    private Path path(float[] corners) {
        area.rewind();
        area.moveTo(corners[0], corners[1]);
        for (int i = 2; i < corners.length; i += 2) area.lineTo(corners[i], corners[i + 1]);
        area.close();
        return area;
    }

    private Paint paint(int color, float width, boolean dashed) {
        if (width > 0) return line(color, width, dashed ? dash(width) : null);
        fill.setColor(color);
        return fill;
    }

    private Paint line(int color, float width, DashPathEffect dash) {
        line.setColor(color);
        line.setStrokeWidth(width);
        line.setPathEffect(dash);
        return line;
    }

    /** The round ends make each dash longer by its width. */
    private DashPathEffect dash(float width) {
        for (int i = 0; i < DASHES; i++) {
            if (dashes[i] != null && dashWidths[i] == width) return dashes[i];
        }
        int at = nextDash++ % DASHES;
        dashWidths[at] = width;
        return dashes[at] = new DashPathEffect(new float[]{width * DASH, width * SPACE}, 0);
    }
}
