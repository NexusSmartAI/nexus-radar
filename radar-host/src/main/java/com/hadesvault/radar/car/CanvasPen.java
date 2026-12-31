/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.car;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.DashPathEffect;
import android.graphics.LightingColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;

import com.hadesvault.radar.Symbols;

/** Draws with a Canvas. One object for each thread. What needs new memory says so in {@link Pen}. */
final class CanvasPen implements Pen {
    private static final int TONES = 32;

    /** Dashes that were in use lately. */
    private static final class Dashes {
        float on, off;
        DashPathEffect effect;
    }

    private static final class Bits implements Picture {
        final Bitmap bitmap;

        Bits(Bitmap b) {
            bitmap = b;
        }

        @Override
        public int bytes() {
            return bitmap.getAllocationByteCount();
        }
    }

    private final Context context;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint calm = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint copy = new Paint(Paint.FILTER_BITMAP_FLAG);
    /** For each brightness of a copied picture; steps that nobody can tell apart. */
    private final LightingColorFilter[] tones = new LightingColorFilter[TONES];
    private int toned;
    private final Dashes[] dashes = {new Dashes(), new Dashes()};
    /** Each is read when it is drawn for the first time. */
    private final Path[] shapes = new Path[Shape.values().length];
    private final Path area = new Path();
    private final DashPathEffect lane = new DashPathEffect(new float[]{56, 40}, 0);
    /** Loaded when the first one is drawn: the still picture has none. */
    private Symbols symbols;
    private Canvas canvas;

    CanvasPen(Context c) {
        context = c;
        fill.setDither(true);
        calm.setColorFilter(new ColorMatrixColorFilter(Palette.CALM));
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    }

    /** Makes the pictures of the figures. For one thread, not the one that shows them. */
    static Figures.Maker maker(Context c) {
        CanvasPen pen = new CanvasPen(c);
        return (width, height, drawing) -> {
            try {
                Bitmap b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                pen.on(new Canvas(b));
                drawing.draw(pen);
                b.prepareToDraw();
                return new Bits(b);
            } catch (OutOfMemoryError e) {
                return null;
            }
        };
    }

    private Path path(Shape s) {
        Path known = shapes[s.ordinal()];
        if (known != null) return known;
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
        return shapes[s.ordinal()] = p;
    }

    void on(Canvas c) {
        canvas = c;
    }

    @Override
    public void push(float x, float y, float scale, float turn) {
        canvas.save();
        canvas.translate(x, y);
        if (turn != 0) canvas.rotate(turn);
        canvas.scale(scale, scale);
    }

    @Override
    public void pop() {
        canvas.restore();
    }

    @Override
    public void fill(Shape s, int color) {
        fill.setColor(color);
        canvas.drawPath(path(s), fill);
    }

    @Override
    public void fill(Shape s, Fade f) {
        faded(path(s), f, fill);
    }

    @Override
    public void stroke(Shape s, int color, float width) {
        canvas.drawPath(path(s), line(color, width, null));
    }

    @Override
    public void soft(Shape s, int color, float width, float blur) {
        Paint p = paint(color, width);
        // Android makes 0.577 times the radius and a half more of it.
        p.setMaskFilter(new BlurMaskFilter(Math.max(0.1f, (blur - 0.5f) / 0.57735f), BlurMaskFilter.Blur.NORMAL));
        canvas.drawPath(path(s), p);
        p.setMaskFilter(null);
    }

    @Override
    public void dashes(Shape s, int color, float width, float on, float off) {
        canvas.drawPath(path(s), line(color, width, new DashPathEffect(new float[]{on, off}, 0)));
    }

    @Override
    public void circle(float x, float y, float r, int color, float width) {
        canvas.drawCircle(x, y, r, paint(color, width));
    }

    @Override
    public void oval(float x, float y, float rx, float ry, int color, float width) {
        canvas.drawOval(x - rx, y - ry, x + rx, y + ry, paint(color, width));
    }

    @Override
    public void arc(float x, float y, float rx, float ry, float start, float sweep, int color, float width, float on, float off) {
        canvas.drawArc(x - rx, y - ry, x + rx, y + ry, start, sweep, false, line(color, width, on > 0 ? effect(on, off) : null));
    }

    @Override
    public void broken(float x, float y, float rx, float ry, float start, float sweep, int color, float width, float on, float off) {
        line.setStrokeCap(Paint.Cap.BUTT);
        arc(x, y, rx, ry, start, sweep, color, width, on, off);
        line.setStrokeCap(Paint.Cap.ROUND);
    }

    private DashPathEffect effect(float on, float off) {
        Dashes d = dashes[0];
        if (d.on != on || d.off != off) {
            d = dashes[1];
            dashes[1] = dashes[0];
            dashes[0] = d;
        }
        if (d.on != on || d.off != off) {
            d.on = on;
            d.off = off;
            d.effect = new DashPathEffect(new float[]{on, off}, 0);
        }
        return d.effect;
    }

    @Override
    public void arc(float x, float y, float rx, float ry, float start, float sweep, Fade f, float width) {
        area.rewind();
        area.addArc(x - rx, y - ry, x + rx, y + ry, start, sweep);
        faded(area, f, line(Color.WHITE, width, null));
    }

    @Override
    public void box(float l, float t, float r, float b, float round, int color, float width) {
        canvas.drawRoundRect(l, t, r, b, round, round, paint(color, width));
    }

    @Override
    public void area(float[] corners, int color, float width) {
        canvas.drawPath(path(corners), paint(color, width));
    }

    @Override
    public void area(float[] corners, Fade f, float width) {
        faded(path(corners), f, paint(Color.WHITE, width));
    }

    private void faded(Path path, Fade f, Paint p) {
        p.setColor(Color.WHITE);
        p.setShader(shader(f));
        canvas.drawPath(path, p);
        p.setShader(null);
    }

    static Shader shader(Fade f) {
        return f.radius > 0 ? new RadialGradient(f.x0, f.y0, f.radius, f.colors, f.at, Shader.TileMode.CLAMP)
                : new LinearGradient(f.x0, f.y0, f.x1, f.y1, f.colors, f.at, Shader.TileMode.CLAMP);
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
        symbols.draw(canvas, symbol, left, top, size, calm);
    }

    @Override
    public void picture(Picture p, float left, float top, float tone, int ground, float strength) {
        copy.setAlpha(Math.round(255 * strength));
        copy.setColorFilter(tone(Math.round(tone * TONES), ground));
        canvas.drawBitmap(((Bits) p).bitmap, left, top, copy);
    }

    /** Null for the picture as it is. The first drawing with a brightness makes its filter. */
    private LightingColorFilter tone(int step, int ground) {
        if (step >= TONES) return null;
        if (toned != ground) for (int i = 0; i < TONES; i++) tones[i] = null;
        toned = ground;
        if (tones[step] == null) {
            float part = (float) step / TONES;
            int times = Math.round(255 * part);
            tones[step] = new LightingColorFilter(Color.rgb(times, times, times), Coat.mix(ground, Color.BLACK, part));
        }
        return tones[step];
    }

    private Path path(float[] corners) {
        area.rewind();
        area.moveTo(corners[0], corners[1]);
        for (int i = 2; i < corners.length; i += 2) area.lineTo(corners[i], corners[i + 1]);
        area.close();
        return area;
    }

    private Paint paint(int color, float width) {
        if (width > 0) return line(color, width, null);
        fill.setColor(color);
        return fill;
    }

    private Paint line(int color, float width, DashPathEffect dash) {
        line.setColor(color);
        line.setStrokeWidth(width);
        line.setPathEffect(dash);
        return line;
    }
}
