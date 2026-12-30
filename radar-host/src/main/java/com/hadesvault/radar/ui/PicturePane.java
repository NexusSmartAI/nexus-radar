/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.hadesvault.radar.Marks;
import com.hadesvault.radar.Names;
import com.hadesvault.radar.host.R;
import com.hadesvault.radar.core.Banner;
import com.hadesvault.radar.core.RadarState;
import com.hadesvault.radar.core.SourceView;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.source.Geometry;
import com.hadesvault.radar.core.source.PictureSink;
import com.hadesvault.radar.core.source.RawFrame;

/**
 * Shows one source in its true shape, with its place, boxes and alert border. An old picture could be taken for a live
 * one, so a cover hides it unless the source is live. Register it as a sink only while it is visible.
 */
final class PicturePane extends ViewGroup implements PictureSink {
    private static final long MIN_INTERVAL_MS = 50;
    /** More pixels would only cost time: the cameras give about 640x480. */
    private static final int MAX_W = 800;
    private static final int MAX_H = 480;

    private final Layer layer;
    private final OverlayView overlay;
    private final TextView cover;
    private final String label;
    private final Paint border = new Paint();
    private final TextView name;
    private View editor;
    private AlertLevel level = AlertLevel.NONE;
    private volatile String sourceId;
    /** Width in the high and height in the low half; written by the main thread. */
    private volatile long room;
    private volatile long shape = 4L << 32 | 3;
    private long shownShape = shape;

    /** @param label shown on the cover, for example the place */
    PicturePane(Context c, String sourceId, String label) {
        super(c);
        this.sourceId = sourceId;
        this.label = label;
        layer = new Layer(c);
        overlay = new OverlayView(c);
        cover = Look.text(c, "", Look.TEXT, R.color.text);
        cover.setGravity(Gravity.CENTER);
        cover.setBackgroundColor(c.getColor(R.color.surface));
        cover(R.string.no_live_picture);
        addView(layer);
        addView(overlay);
        addView(cover);
        name = Look.text(c, label, Look.TEXT, R.color.text);
        name.setTextColor(Marks.color(AlertLevel.NONE));
        name.setBackgroundColor(Marks.PLATE);
        int pad = Look.dp(c, 8);
        name.setPadding(pad, pad / 4, pad, pad / 4);
        addView(name);
        border.setStyle(Paint.Style.STROKE);
    }

    /** A view that lies exactly over the picture; for the set-up. */
    void setEditor(View v) {
        editor = v;
        name.setVisibility(GONE);
        addView(v, 2);
    }

    void show(RadarState state) {
        SourceView s = state.source(sourceId);
        boolean live = s != null && s.live();
        int covered = live ? INVISIBLE : VISIBLE;
        if (cover.getVisibility() != covered) cover.setVisibility(covered);
        if (editor == null) name.setVisibility(live ? VISIBLE : INVISIBLE);
        // The states of the detection say nothing about a missing picture.
        boolean camera = s != null && s.banner.compareTo(Banner.NOT_AVAILABLE) < 0;
        if (!live) cover(camera ? Names.of(s) : R.string.no_live_picture);
        overlay.show(live && s.banner.live() ? s.scene : null);
        // Also around a covered picture: a lost camera is an alert of its own.
        AlertLevel now = sourceId.equals(state.alert.sourceId) ? state.alert.level : AlertLevel.NONE;
        if (now != level) {
            level = now;
            invalidate();
        }
        if (shape != shownShape) requestLayout();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        float width = Look.dp(getContext(), OverlayView.border(level));
        if (width == 0) return;
        border.setColor(Marks.color(level));
        border.setStrokeWidth(width);
        canvas.drawRect(width / 2, width / 2, getWidth() - width / 2, getHeight() - width / 2, border);
    }

    private void cover(int text) {
        String now = getContext().getString(R.string.main_source_state, label, getContext().getString(text));
        if (!now.contentEquals(cover.getText())) cover.setText(now);
    }

    @Override
    public void onPicture(String id, RawFrame frame) {
        long space = room;
        if (!id.equals(sourceId) || space == 0) return;
        shape = (long) frame.width() << 32 | frame.height();
        int w = Math.min(MAX_W, (int) (space >> 32));
        int h = Math.min(MAX_H, (int) space);
        long fit = Geometry.fit(frame.width(), frame.height(), w, h);
        if (fit != 0) layer.take(frame, (int) (fit >> 32), (int) fit);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        int h = MeasureSpec.getSize(heightSpec);
        setMeasuredDimension(w, h);
        shownShape = shape;
        long fit = Geometry.fit((int) (shownShape >> 32), (int) shownShape, w, h);
        int cw = MeasureSpec.makeMeasureSpec((int) (fit >> 32), MeasureSpec.EXACTLY);
        int ch = MeasureSpec.makeMeasureSpec((int) fit, MeasureSpec.EXACTLY);
        layer.measure(cw, ch);
        overlay.measure(cw, ch);
        if (editor != null) editor.measure(cw, ch);
        name.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED);
        cover.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = layer.getMeasuredWidth();
        int h = layer.getMeasuredHeight();
        int x = (r - l - w) / 2;
        int y = (b - t - h) / 2;
        layer.layout(x, y, x + w, y + h);
        overlay.layout(x, y, x + w, y + h);
        if (editor != null) editor.layout(x, y, x + w, y + h);
        // Inside the widest border.
        int in = Look.dp(getContext(), OverlayView.border(AlertLevel.DANGER));
        name.layout(in, in, in + name.getMeasuredWidth(), in + name.getMeasuredHeight());
        cover.layout(0, 0, r - l, b - t);
        room = (long) (r - l) << 32 | (b - t);
    }

    /** The picture itself. New memory only when the size changes. */
    static class Layer extends View {
        private final Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Rect target = new Rect();
        private final Object lock = new Object();
        // Guarded by lock.
        private int[] pixels = {};
        private int width;
        private int height;
        private boolean fresh;
        private long tookMs;
        // Main thread.
        private Bitmap bitmap;

        Layer(Context c) {
            super(c);
        }

        /** Source thread. */
        void take(RawFrame frame, int w, int h) {
            synchronized (lock) {
                long now = SystemClock.elapsedRealtime();
                if (fresh || now - tookMs < MIN_INTERVAL_MS) return;
                tookMs = now;
                if (pixels.length != w * h) pixels = new int[w * h];
                frame.argb(pixels, w, h);
                width = w;
                height = h;
                fresh = true;
            }
            postInvalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            synchronized (lock) {
                if (fresh) {
                    if (bitmap == null || bitmap.getWidth() != width || bitmap.getHeight() != height) {
                        bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                    }
                    bitmap.setPixels(pixels, 0, width, 0, 0, width, height);
                    fresh = false;
                }
            }
            if (bitmap == null) return;
            target.set(0, 0, getWidth(), getHeight());
            canvas.drawBitmap(bitmap, null, target, smooth);
            over(canvas, bitmap, target, smooth);
        }

        /** For what belongs to the picture itself. */
        protected void over(Canvas canvas, Bitmap bitmap, Rect target, Paint smooth) {
        }
    }
}
