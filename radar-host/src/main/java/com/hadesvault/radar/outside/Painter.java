/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;

import com.hadesvault.radar.KeptTheme;
import com.hadesvault.radar.Marks;
import com.hadesvault.radar.Names;
import com.hadesvault.radar.Watch;
import com.hadesvault.radar.car.CarPainter;
import com.hadesvault.radar.car.Shortage;
import com.hadesvault.radar.Symbols;
import com.hadesvault.radar.core.Scene;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Geometry;

import java.util.HashMap;
import java.util.Map;

/**
 * Draws the car from above, or pictures, boxes, symbols and the alert, for panel, window and widget. One object for each surface and one thread.
 * Memory is needed only when the content or a size changes, not for each picture.
 */
final class Painter {
    private static final int BACK = 0xFF101416;
    private static final float SYMBOL = 2.2f;
    /** Height of a line with its plate. */
    private static final float LINE = 1.4f;

    /** A text that was made to fit. Kept, because measuring and cutting need memory. */
    private static final class Line {
        String wanted;
        float room;
        float wantedSize;
        String text;
        float size;
        float width;
    }

    private final Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint plate = new Paint();
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Rect target = new Rect();
    private final Scene scene = new Scene();
    private final Marks marks;
    private final Context context;
    private final CarPainter car;
    private final Map<String, Bitmap> bitmaps = new HashMap<>();
    private final Shortage shortage = new Shortage();
    /** In the order of drawing: two for each of the four tiles, and one for the alert. */
    private final Line[] lines = new Line[4 * 2 + 1];
    private final Pictures.Reader reader = this::take;
    private final String unseen;
    /** In pixels of the canvas; no text is smaller. */
    private float least;
    private int nextLine;
    private Shown last;
    /** The thing of the alert was drawn in one of the pictures. */
    private boolean marked;
    private String reading;

    Painter(Context c) {
        context = c;
        car = new CarPainter(c, true);
        unseen = c.getString(Names.brief(Watch.NOT));
        least = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TextFit.LEAST_SP, c.getResources().getDisplayMetrics());
        marks = new Marks(c);
        line.setStyle(Paint.Style.STROKE);
        plate.setColor(Marks.PLATE);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        for (int i = 0; i < lines.length; i++) lines[i] = new Line();
    }

    /** See {@link CarPainter#waits}. */
    boolean waits() {
        return last != null && last.car != null && car.waits();
    }

    /** See {@link CarPainter#differs}. */
    boolean differs(Shown s, long now) {
        return s.car != null && car.differs(s.car, now);
    }

    /** Frees all pictures while nothing is shown. The next drawing makes them again. */
    void rest() {
        car.rest();
        bitmaps.clear();
        last = null;
    }

    /** For a canvas that is not shown pixel by pixel. */
    void leastText(float pixels) {
        least = pixels;
        car.leastText(pixels);
    }

    /** @return true when something is on its way and should be drawn again soon, without waiting for something new */
    boolean draw(Canvas c, int w, int h, Shown s, Pictures pictures) {
        if (last != s) {
            // The memory of the display that is not used now.
            if (s.car == null && last != null && last.car != null) car.rest();
            last = s;
            bitmaps.keySet().retainAll(s.ids());
        }
        if (s.car != null) {
            car.theme(KeptTheme.of(context));
            return car.draw(c, w, h, s.car, SystemClock.elapsedRealtime());
        }
        pictures(c, w, h, s, pictures);
        return false;
    }

    private void pictures(Canvas c, int w, int h, Shown s, Pictures pictures) {
        c.drawColor(BACK);
        nextLine = 0;
        float size = TextFit.usual(w, h, least);
        int n = s.tiles.size();
        if (n == 0) {
            message(c, s, w, h, size);
            return;
        }
        int columns = ViewChoice.columns(n, w, h);
        int rows = ViewChoice.rows(n, columns);
        marked = false;
        for (int i = 0; i < n; i++) {
            int row = i / columns;
            // The last row can have fewer views; they share its whole width.
            int inRow = Math.min(columns, n - row * columns);
            int at = i - row * columns;
            int x = at * w / inRow;
            int y = row * h / rows;
            tile(c, x, y, (at + 1) * w / inRow - x, (row + 1) * h / rows - y, size, s.tiles.get(i), pictures);
        }
        if (s.level != AlertLevel.NONE) alert(c, s, w, h, size);
    }

    /** No picture at all: what is wrong and, below, what helps. */
    private void message(Canvas c, Shown s, int w, int h, float size) {
        boolean two = !s.hint.isEmpty() && h >= size * 4;
        label(c, s.title, s.title, 0, w, two ? h / 2f - size * 1.7f : (h - size * 1.4f) / 2, size * 1.2f, AlertLevel.NONE);
        if (two) label(c, s.hint, s.hint, 0, w, h / 2f + size * 0.3f, size, AlertLevel.NONE);
    }

    private void take(int[] pixels, int w, int h) {
        Bitmap b = bitmaps.get(reading);
        if (b == null || b.getWidth() != w || b.getHeight() != h) {
            bitmaps.remove(reading);
            long now = SystemClock.elapsedRealtime();
            b = shortage.lasts(now) ? null : shortage.make(() -> Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888));
            if (shortage.begins(now)) car.rest();
            if (b == null) return;
            bitmaps.put(reading, b);
        }
        b.setPixels(pixels, 0, w, 0, 0, w, h);
    }

    private void tile(Canvas c, int x, int y, int w, int h, float size, Shown.Tile t, Pictures pictures) {
        reading = t.id;
        // Without memory for the picture there is none to show, as with one that is too old.
        boolean live = t.live && pictures.read(t.id, reader) && bitmaps.get(t.id) != null;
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
            if (t.scene != null) {
                t.scene.copyTo(scene);
                float mark = Math.max(32, size * 1.6f);
                marks.draw(c, scene, target.left, target.top, fw, fh, mark, mark * 1.8f, Math.max(1.5f, size * 0.1f));
                marked |= Shown.marked(scene, last.symbol, t.level);
            }
        } else {
            // Also when the source says it is live: the last picture is too old to be shown.
            float middle = Math.max(least, size * 0.8f);
            label(c, unseen, unseen, x, w, y + (h - size) / 2, middle, AlertLevel.NONE);
        }
        // Always the place: a view must not be taken for another one.
        label(c, live ? t.label : t.place, t.place, x, w, y, Math.max(least, size * 0.7f), AlertLevel.NONE);
        if (t.level.compareTo(AlertLevel.WARNING) >= 0) {
            float width = size * (t.level == AlertLevel.DANGER ? 0.5f : 0.3f);
            line.setColor(Marks.color(t.level));
            line.setStrokeWidth(width);
            c.drawRect(x + width / 2, y + width / 2, x + w - width / 2, y + h - width / 2, line);
        }
        c.restore();
    }

    /** The words at the lower edge, and the symbol beside them unless its thing has a mark in a picture. */
    private void alert(Canvas c, Shown s, int w, int h, float size) {
        float symbol = s.symbol == Symbols.NONE || marked ? 0 : size * SYMBOL;
        Line l = fit(s.alert, s.alertBrief, w - size * 1.5f - symbol, size);
        float height = Math.max(symbol, size * 1.4f);
        float left = (w - l.width - symbol) / 2;
        float top = h - height - size * 0.2f;
        c.drawRect(left - size * 0.4f, top, left + symbol + l.width + size * 0.6f, top + height, plate);
        if (symbol > 0) marks.symbol(c, s.symbol, left - size * 0.2f, top, symbol);
        write(c, l, left + symbol, top + height / 2, s.level);
    }

    /** One centred line on a dark plate, see {@link #fit}. */
    private void label(Canvas c, String s, String brief, int x, int w, float top, float size, AlertLevel color) {
        Line l = fit(s, brief, w - size, size);
        float left = x + (w - l.width) / 2;
        c.drawRect(left - size * 0.4f, top, left + l.width + size * 0.4f, top + size * 1.4f, plate);
        write(c, l, left, top + size * 0.7f, color);
    }

    private void write(Canvas c, Line l, float left, float middle, AlertLevel color) {
        text.setColor(Marks.color(color));
        text.setTextSize(l.size);
        c.drawText(l.text, left, middle - (text.ascent() + text.descent()) / 2, text);
    }

    /** A long text gets a little smaller; when that is not enough, the brief one stands for it. */
    private Line fit(String s, String brief, float room, float size) {
        Line l = lines[nextLine++ % lines.length];
        if (s.equals(l.wanted) && l.room == room && l.wantedSize == size) return l;
        l.wanted = s;
        l.room = room;
        l.wantedSize = size;
        l.text = s;
        text.setTextSize(size);
        l.size = TextFit.size(text.measureText(s), room, size, least);
        if (l.size == 0) {
            l.text = brief;
            l.size = TextFit.size(text.measureText(brief), room, size, least);
        }
        if (l.size == 0) {
            l.size = least;
            text.setTextSize(least);
            l.text = TextUtils.ellipsize(brief, text, Math.max(0, room), TextUtils.TruncateAt.END).toString();
        }
        text.setTextSize(l.size);
        l.width = text.measureText(l.text);
        return l;
    }
}
