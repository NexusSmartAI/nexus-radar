package com.hadesvault.radar.outside;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;

import com.hadesvault.radar.R;
import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Geometry;

import java.util.HashMap;
import java.util.Map;

/** Draws pictures, boxes and the alert for panel, window and widget. One object for each surface and one thread. */
final class Painter {
    // Colours on a camera picture, the same by day and night. Text stands on its own dark plate.
    private static final int BACK = 0xFF101416;
    private static final int PLATE = 0xD9101416;
    private static final int SEEN = 0xFFEEF1F2;
    private static final int NOTICE = 0xFF7AB8FF;
    private static final int WARNING = 0xFFF2C14E;
    private static final int DANGER = 0xFFFF5449;

    private final Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint plate = new Paint();
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Rect target = new Rect();
    private final Scene scene = new Scene();
    private final Map<String, Bitmap> bitmaps = new HashMap<>();
    private final String old;

    Painter(Context c) {
        old = c.getString(R.string.outside_no_picture);
        line.setStyle(Paint.Style.STROKE);
        plate.setColor(PLATE);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    }

    void draw(Canvas c, int w, int h, Shown s, Pictures pictures) {
        c.drawColor(BACK);
        float size = Math.max(14, Math.min(40, Math.min(w, h) * 0.1f));
        bitmaps.keySet().retainAll(s.ids());
        int n = s.tiles.size();
        if (n == 0) {
            label(c, s.message, 0, w, (h - size) / 2, size, SEEN);
            return;
        }
        int columns = ViewChoice.columns(n, w, h);
        int rows = ViewChoice.rows(n, columns);
        for (int i = 0; i < n; i++) {
            int x = i % columns * w / columns;
            int y = i / columns * h / rows;
            tile(c, x, y, (i % columns + 1) * w / columns - x, (i / columns + 1) * h / rows - y, size,
                    s.tiles.get(i), pictures);
        }
        if (s.level != AlertLevel.NONE) label(c, s.alert, 0, w, h - size * 1.6f, size, color(s.level));
    }

    private void tile(Canvas c, int x, int y, int w, int h, float size, Shown.Tile t, Pictures pictures) {
        boolean live = t.problem == null && pictures.read(t.id, (pixels, pw, ph) -> {
            Bitmap b = bitmaps.get(t.id);
            if (b == null || b.getWidth() != pw || b.getHeight() != ph) {
                b = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
                bitmaps.put(t.id, b);
            }
            b.setPixels(pixels, 0, pw, 0, 0, pw, ph);
        });
        c.save();
        c.clipRect(x, y, x + w, y + h);
        if (live) {
            Bitmap b = bitmaps.get(t.id);
            long fit = Geometry.fit(b.getWidth(), b.getHeight(), w, h);
            int fw = (int) (fit >> 32);
            int fh = (int) fit;
            target.set(0, 0, fw, fh);
            target.offset(x + (w - fw) / 2, y + (h - fh) / 2);
            c.drawBitmap(b, null, target, smooth);
            if (t.scene != null) boxes(c, t.scene, size);
        } else {
            label(c, t.problem == null ? old : t.problem, x, w, y + (h - size) / 2, size * 0.8f, SEEN);
        }
        // Always the place: a view must not be taken for another one.
        label(c, t.place, x, w, y, size * 0.7f, SEEN);
        if (live && t.note != null) label(c, t.note, x, w, y + size, size * 0.6f, NOTICE);
        if (t.level.compareTo(AlertLevel.WARNING) >= 0) {
            float width = size * (t.level == AlertLevel.DANGER ? 0.5f : 0.3f);
            line.setColor(color(t.level));
            line.setStrokeWidth(width);
            c.drawRect(x + width / 2, y + width / 2, x + w - width / 2, y + h - width / 2, line);
        }
        c.restore();
    }

    private void boxes(Canvas c, Scene from, float size) {
        from.copyTo(scene);
        line.setStrokeWidth(Math.max(2, size * 0.12f));
        for (int i = 0; i < scene.count; i++) {
            line.setColor(color(scene.levels[i]));
            c.drawRect(target.left + scene.boxes[i * 4] * target.width(), target.top + scene.boxes[i * 4 + 1] * target.height(),
                    target.left + scene.boxes[i * 4 + 2] * target.width(),
                    target.top + scene.boxes[i * 4 + 3] * target.height(), line);
        }
    }

    /** One centred line on a dark plate, smaller when it is long. */
    private void label(Canvas c, String s, int x, int w, float top, float size, int color) {
        float room = w - size;
        text.setColor(color);
        text.setTextSize(size);
        float width = text.measureText(s);
        if (width > room) {
            text.setTextSize(size * Math.max(0.6f, room / width));
            s = TextUtils.ellipsize(s, text, room, TextUtils.TruncateAt.END).toString();
            width = text.measureText(s);
        }
        float left = x + (w - width) / 2;
        c.drawRect(left - size * 0.4f, top, left + width + size * 0.4f, top + size * 1.4f, plate);
        c.drawText(s, left, top + size * 0.2f - text.ascent(), text);
    }

    private static int color(AlertLevel level) {
        switch (level) {
            case NOTICE: return NOTICE;
            case WARNING: return WARNING;
            case DANGER: return DANGER;
            default: return SEEN;
        }
    }
}
