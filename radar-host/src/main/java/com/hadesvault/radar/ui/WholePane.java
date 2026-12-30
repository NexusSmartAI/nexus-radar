/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.hadesvault.radar.Marks;
import com.hadesvault.radar.Names;
import com.hadesvault.radar.core.feature.AlertLevel;
import com.hadesvault.radar.core.layout.LayoutChoice;
import com.hadesvault.radar.core.source.Geometry;
import com.hadesvault.radar.core.source.Place;
import com.hadesvault.radar.core.source.RawFrame;
import com.hadesvault.radar.core.source.SourceConfig;
import com.hadesvault.radar.host.R;

import java.util.function.Consumer;

/**
 * The whole live picture of a recorder in the set-up, with its views and what was said about each. A mirrored view is shown
 * mirrored, as Radar will use it. Without a new picture a cover hides the old one, because it could be taken for a live one.
 */
final class WholePane extends ViewGroup {
    /** One conversion of the whole picture is enough work for a slow player. */
    private static final long LEAST_MS = 100;
    static final long LIVE_MS = 1500;
    private static final int MAX_W = 800, MAX_H = 480;
    // On a camera picture, the same by day and night, as in EditView.
    private static final int LIGHT = 0xFFEEF1F2, DARK = 0xB3101416, SHADE = 0x8C101416;

    private final Picture picture;
    private final TextView cover;
    private View editor;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect part = new Rect();
    private final float dp;
    private final int accent;
    /** By the order of Place, and the last one for a view that is not used. */
    private final String[] names = new String[Place.values().length + 1];
    private Borders borders;
    private RecorderSteps steps;
    private Consumer<LayoutChoice.View> tap;
    /** The borders of what Radar proposes, before the owner has said anything; or null. */
    private LayoutChoice proposal;
    private volatile long room;
    private volatile long shape = 16L << 32 | 9;
    private volatile long cameMs;
    private long shownShape = shape;
    // Thread of the recorder only.
    private long tookMs;

    WholePane(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        accent = Marks.color(AlertLevel.NOTICE);
        picture = new Picture(c);
        for (Place p : Place.values()) names[p.ordinal()] = Names.begin(c.getString(Names.of(p)));
        names[names.length - 1] = c.getString(R.string.rec_not_used);
        paint.setTextSize(Look.sp(c, Look.TITLE));
        cover = Look.text(c, "", Look.TEXT, R.color.text);
        cover.setGravity(Gravity.CENTER);
        cover.setBackgroundColor(c.getColor(R.color.surface));
        int pad = Look.dp(c, 24);
        cover.setPadding(pad, pad, pad, pad);
        addView(picture);
        addView(cover);
        setContentDescription(c.getText(R.string.setup_picture));
    }

    /** The owner moves the frames instead of looking at the views. @param v lies exactly over the picture; both null: it is over */
    void borders(Borders frames, View v) {
        if (editor != null) removeView(editor);
        borders = frames;
        editor = v;
        if (v != null) addView(v, 1);
        picture.invalidate();
    }

    /** A frame has moved. */
    void moved() {
        picture.invalidate();
        if (editor != null) editor.invalidate();
    }

    /** @param tap gets the view under the finger; null when a tap means nothing now */
    void steps(RecorderSteps steps, LayoutChoice proposal, Consumer<LayoutChoice.View> tap) {
        this.steps = steps;
        this.proposal = proposal;
        this.tap = tap;
        picture.invalidate();
    }

    /** Another video comes; the last picture of this one must not stand for it. */
    void forget() {
        cameMs = 0;
    }

    boolean live() {
        return cameMs != 0 && SystemClock.elapsedRealtime() - cameMs <= LIVE_MS;
    }

    /** From time to time. @param why for the cover, when no picture comes */
    void show(CharSequence why) {
        boolean live = live();
        int covered = live ? INVISIBLE : VISIBLE;
        if (cover.getVisibility() != covered) cover.setVisibility(covered);
        if (!live) Look.set(cover, why);
        if (shape != shownShape) requestLayout();
    }

    /** Thread of the recorder. */
    void take(RawFrame frame) {
        long now = SystemClock.elapsedRealtime();
        cameMs = now;
        long space = room;
        if (space == 0 || now - tookMs < LEAST_MS) return;
        tookMs = now;
        shape = (long) frame.width() << 32 | frame.height();
        long fit = Geometry.fit(frame.width(), frame.height(), Math.min(MAX_W, (int) (space >> 32)), Math.min(MAX_H, (int) space));
        if (fit != 0) picture.take(frame, (int) (fit >> 32), (int) fit);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        int h = MeasureSpec.getSize(heightSpec);
        setMeasuredDimension(w, h);
        shownShape = shape;
        long fit = Geometry.fit((int) (shownShape >> 32), (int) shownShape, w, h);
        int pw = MeasureSpec.makeMeasureSpec((int) (fit >> 32), MeasureSpec.EXACTLY);
        int ph = MeasureSpec.makeMeasureSpec((int) fit, MeasureSpec.EXACTLY);
        picture.measure(pw, ph);
        if (editor != null) editor.measure(pw, ph);
        cover.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = picture.getMeasuredWidth();
        int h = picture.getMeasuredHeight();
        int x = (r - l - w) / 2;
        int y = (b - t - h) / 2;
        picture.layout(x, y, x + w, y + h);
        if (editor != null) editor.layout(x, y, x + w, y + h);
        cover.layout(0, 0, r - l, b - t);
        room = (long) (r - l) << 32 | (b - t);
    }

    /** The picture and, in the same drawing, everything that belongs to its views. */
    private final class Picture extends PicturePane.Layer {
        Picture(Context c) {
            super(c);
            // The buttons beside the picture say the same in words.
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        @SuppressLint("ClickableViewAccessibility")
        public boolean onTouchEvent(MotionEvent e) {
            if (tap == null || steps == null || getWidth() == 0 || getHeight() == 0) return false;
            if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
            LayoutChoice.View v = steps.at((int) (e.getX() * 1000 / getWidth()), (int) (e.getY() * 1000 / getHeight()));
            if (v != null) tap.accept(v);
            return true;
        }

        private void place(LayoutChoice.View v) {
            int w = getWidth();
            int h = getHeight();
            part.set(v.part.x(w), v.part.y(h), v.part.endX(w), v.part.endY(h));
        }

        @Override
        protected void over(Canvas canvas, Bitmap bitmap, Rect target, Paint smooth) {
            if (borders != null) {
                for (int i = 0; i < borders.count(); i++) {
                    SourceConfig f = borders.frame(i);
                    part.set(f.partLeft * getWidth() / 1000, f.partTop * getHeight() / 1000, f.partRight * getWidth() / 1000,
                            f.partBottom * getHeight() / 1000);
                    frame(canvas, DARK, 5);
                    frame(canvas, LIGHT, 2);
                }
                return;
            }
            if (steps == null) return;
            LayoutChoice c = steps.choice() == null ? proposal : steps.choice();
            if (c == null) return;
            boolean asked = steps.choice() != null;
            for (LayoutChoice.View v : c.views) {
                place(v);
                if (asked && v.mirror()) {
                    canvas.save();
                    canvas.clipRect(part);
                    canvas.scale(-1, 1, part.exactCenterX(), 0);
                    canvas.drawBitmap(bitmap, null, target, smooth);
                    canvas.restore();
                }
                if (asked && steps.said(v) && v.place() == null) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(SHADE);
                    canvas.drawRect(part, paint);
                }
            }
            for (LayoutChoice.View v : c.views) {
                place(v);
                frame(canvas, DARK, 5);
                frame(canvas, LIGHT, 2);
            }
            if (!asked) return;
            LayoutChoice.View now = steps.marked();
            if (now != null && c.views.size() > 1) {
                place(now);
                frame(canvas, DARK, 10);
                frame(canvas, accent, 7);
            }
            for (LayoutChoice.View v : c.views) {
                place(v);
                name(canvas, v);
            }
        }

        private void frame(Canvas canvas, int color, float width) {
            float half = width * dp / 2;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(width * dp);
            paint.setColor(color);
            canvas.drawRect(part.left + half, part.top + half, part.right - half, part.bottom - half, paint);
        }

        /** The side, or a question mark while nothing was said. Above, where it hides little of what the owner looks at. */
        private void name(Canvas canvas, LayoutChoice.View v) {
            String text = !steps.said(v) ? "?" : names[v.place() == null ? names.length - 1 : v.place().ordinal()];
            float w = paint.measureText(text) + 24 * dp;
            float h = 44 * dp;
            float x = part.exactCenterX();
            float y = part.top + 12 * dp + h / 2;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Marks.PLATE);
            canvas.drawRoundRect(x - w / 2, y - h / 2, x + w / 2, y + h / 2, 10 * dp, 10 * dp, paint);
            paint.setColor(LIGHT);
            canvas.drawText(text, x - w / 2 + 12 * dp, y - (paint.ascent() + paint.descent()) / 2, paint);
        }
    }
}
